package xyz.activityplus.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import xyz.activityplus.android.pro.BackgroundDelta
import java.time.ZoneId

/**
 * Background battery per app from Android's own report, in its own small file: the last raw
 * reading to subtract from, each interval between two readings, and the sum per app per day.
 * Created only once the automatic measurement has run; 30 days, like the history.
 */
class BackgroundStore private constructor(context: Context) : SQLiteOpenHelper(context, FILE, null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        // One row: the last reading, per uid as BackgroundDelta.encode text.
        db.execSQL("CREATE TABLE last(id INTEGER PRIMARY KEY, ts INTEGER, on_battery_ms INTEGER, start_clock INTEGER, hw_mah REAL, uids TEXT)")
        db.execSQL(
            """
            CREATE TABLE days(
                day TEXT NOT NULL, pkg TEXT NOT NULL,
                mah REAL NOT NULL, cpu_ms INTEGER NOT NULL, wakelock_ms INTEGER NOT NULL,
                PRIMARY KEY(day, pkg)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE TABLE intervals(to_ts INTEGER PRIMARY KEY, from_ts INTEGER, reset INTEGER, hw_mah REAL)")
        db.execSQL(
            """
            CREATE TABLE interval_apps(
                to_ts INTEGER NOT NULL, pkg TEXT NOT NULL,
                mah REAL NOT NULL, cpu_ms INTEGER NOT NULL, wakelock_ms INTEGER NOT NULL,
                PRIMARY KEY(to_ts, pkg)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    data class AppDay(val pkg: String, val mah: Double, val cpuMs: Long, val wakelockMs: Long)

    /** Several intervals summed, e.g. last night. */
    data class Span(val fromMillis: Long, val toMillis: Long, val apps: List<AppDay>, val hardwareMah: Double) {
        val totalMah get() = apps.sumOf { it.mah } + hardwareMah
    }

    fun lastSnapshot(): BackgroundDelta.Snapshot? =
        readableDatabase.rawQuery("SELECT ts, on_battery_ms, start_clock, hw_mah, uids FROM last WHERE id = 0", null).use { c ->
            if (!c.moveToFirst()) null
            else BackgroundDelta.Snapshot(
                timeMillis = c.getLong(0),
                onBatteryMs = if (c.isNull(1)) null else c.getLong(1),
                startClockMillis = if (c.isNull(2)) null else c.getLong(2),
                byUid = BackgroundDelta.decode(c.getString(4) ?: ""),
                hardwareMah = c.getDouble(3),
            )
        }

    /** Keeps [snapshot] as the new base and books [interval] per day, all in one transaction. */
    fun save(snapshot: BackgroundDelta.Snapshot, interval: BackgroundDelta.Interval?, zone: ZoneId) {
        val db = writableDatabase
        db.transaction {
            db.insertWithOnConflict("last", null, ContentValues().apply {
                put("id", 0); put("ts", snapshot.timeMillis); put("on_battery_ms", snapshot.onBatteryMs)
                put("start_clock", snapshot.startClockMillis); put("hw_mah", snapshot.hardwareMah)
                put("uids", BackgroundDelta.encode(snapshot.byUid))
            }, SQLiteDatabase.CONFLICT_REPLACE)
            if (interval != null) {
                db.insertWithOnConflict("intervals", null, ContentValues().apply {
                    put("to_ts", interval.toMillis); put("from_ts", interval.fromMillis)
                    put("reset", if (interval.reset) 1 else 0); put("hw_mah", interval.hardwareMah)
                }, SQLiteDatabase.CONFLICT_REPLACE)
                // Per interval only rows worth showing; the day sums below keep everything.
                for (a in interval.apps.filter { it.mah >= 0.05 || it.wakelockMs >= 60_000 }) {
                    db.insertWithOnConflict("interval_apps", null, ContentValues().apply {
                        put("to_ts", interval.toMillis); put("pkg", a.pkg)
                        put("mah", a.mah); put("cpu_ms", a.cpuMs); put("wakelock_ms", a.wakelockMs)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
                for ((day, share) in BackgroundDelta.splitByDay(interval.fromMillis, interval.toMillis, zone)) {
                    for (a in interval.apps) addDay(db, day, a.scaled(share))
                }
            }
        }
    }

    /** No UPSERT: Android 10 ships SQLite 3.22. */
    private fun addDay(db: SQLiteDatabase, day: String, a: BackgroundDelta.Usage) {
        db.execSQL(
            "UPDATE days SET mah = mah + ?, cpu_ms = cpu_ms + ?, wakelock_ms = wakelock_ms + ? WHERE day = ? AND pkg = ?",
            arrayOf<Any>(a.mah, a.cpuMs, a.wakelockMs, day, a.pkg),
        )
        if (db.compileStatement("SELECT changes()").use { it.simpleQueryForLong() } == 0L) {
            db.insert("days", null, ContentValues().apply {
                put("day", day); put("pkg", a.pkg); put("mah", a.mah); put("cpu_ms", a.cpuMs); put("wakelock_ms", a.wakelockMs)
            })
        }
    }

    /** Per app for one day (yyyy-MM-dd), most first. */
    fun day(day: String): List<AppDay> = range(day, day)

    /** Per app summed over [fromDay]..[toDay] inclusive, most first. */
    fun range(fromDay: String, toDay: String): List<AppDay> {
        val out = ArrayList<AppDay>()
        readableDatabase.rawQuery(
            "SELECT pkg, SUM(mah), SUM(cpu_ms), SUM(wakelock_ms) FROM days WHERE day >= ? AND day <= ? GROUP BY pkg ORDER BY SUM(mah) DESC",
            arrayOf(fromDay, toDay),
        ).use { c -> while (c.moveToNext()) out += AppDay(c.getString(0), c.getDouble(1), c.getLong(2), c.getLong(3)) }
        return out
    }

    /** Every day and app, oldest day first, one row at a time (the export). */
    fun forEachDay(block: (day: String, app: AppDay) -> Unit) {
        readableDatabase.rawQuery("SELECT day, pkg, mah, cpu_ms, wakelock_ms FROM days ORDER BY day, mah DESC", null).use { c ->
            while (c.moveToNext()) block(c.getString(0), AppDay(c.getString(1), c.getDouble(2), c.getLong(3), c.getLong(4)))
        }
    }

    /** One app's mAh per day; days without a row are missing. */
    fun series(pkg: String, fromDay: String, toDay: String): Map<String, Double> {
        val out = HashMap<String, Double>()
        readableDatabase.rawQuery(
            "SELECT day, mah FROM days WHERE pkg = ? AND day >= ? AND day <= ?", arrayOf(pkg, fromDay, toDay),
        ).use { c -> while (c.moveToNext()) out[c.getString(0)] = c.getDouble(1) }
        return out
    }

    /** Days with any reading at all, to tell "app used nothing" from "not measured". */
    fun measuredDays(fromDay: String, toDay: String): Set<String> {
        val out = HashSet<String>()
        readableDatabase.rawQuery("SELECT DISTINCT day FROM days WHERE day >= ? AND day <= ?", arrayOf(fromDay, toDay))
            .use { c -> while (c.moveToNext()) out += c.getString(0) }
        return out
    }

    /** Intervals overlapping the window, apportioned uniformly because their timing is unknown. */
    fun span(afterMillis: Long, toMillis: Long): Span? {
        if (toMillis <= afterMillis) return null
        val args = arrayOf(afterMillis.toString(), toMillis.toString())
        val db = readableDatabase
        val shares = HashMap<Long, Double>()
        var from = Long.MAX_VALUE
        var to = Long.MIN_VALUE
        var hw = 0.0
        db.rawQuery("SELECT from_ts, to_ts, hw_mah FROM intervals WHERE to_ts > ? AND from_ts < ?", args).use { c ->
            while (c.moveToNext()) {
                val start = c.getLong(0); val end = c.getLong(1)
                val share = overlapShare(start, end, afterMillis, toMillis)
                if (share <= 0) continue
                shares[end] = share
                from = minOf(from, maxOf(start, afterMillis)); to = maxOf(to, minOf(end, toMillis))
                hw += c.getDouble(2) * share
            }
        }
        if (shares.isEmpty()) return null
        val apps = LinkedHashMap<String, AppDay>()
        db.rawQuery("SELECT a.to_ts, a.pkg, a.mah, a.cpu_ms, a.wakelock_ms FROM interval_apps a JOIN intervals i ON a.to_ts = i.to_ts WHERE i.to_ts > ? AND i.from_ts < ?", args).use { c ->
            while (c.moveToNext()) {
                val share = shares[c.getLong(0)] ?: continue
                val pkg = c.getString(1); val old = apps[pkg] ?: AppDay(pkg, 0.0, 0, 0)
                apps[pkg] = AppDay(pkg, old.mah + c.getDouble(2) * share,
                    old.cpuMs + (c.getLong(3) * share).toLong(), old.wakelockMs + (c.getLong(4) * share).toLong())
            }
        }
        return Span(from, to, apps.values.sortedByDescending { it.mah }, hw)
    }

    fun meta(key: String): String? =
        readableDatabase.rawQuery("SELECT v FROM meta WHERE k = ?", arrayOf(key)).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    fun setMeta(key: String, value: String) {
        writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("k", key); put("v", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Drops what is past its keeping time, at most once a day. The last time is kept in the file, so a restart does not repeat it. */
    fun pruneDaily(nowMillis: Long, zone: ZoneId) {
        if (nowMillis - (meta(META_PRUNED)?.toLongOrNull() ?: 0L) <= 86_400_000L) return
        val cutoff = nowMillis - 30 * 86_400_000L
        val db = writableDatabase
        db.delete("days", "day < ?", arrayOf(xyz.activityplus.android.pro.BackgroundSchedule.dayKey(cutoff, zone)))
        db.delete("intervals", "to_ts < ?", arrayOf(cutoff.toString()))
        db.delete("interval_apps", "to_ts < ?", arrayOf(cutoff.toString()))
        setMeta(META_PRUNED, nowMillis.toString())
    }

    /**
     * The battery report's unit on this phone (units per mAh, see ChargeUnit), once confirmed; null
     * while unknown. 0.6.2 wrote the same key after a single report.
     */
    fun confirmedUnit(): Double? = meta(META_UNIT_SCALE)?.toDoubleOrNull()?.takeIf { it > 0 }

    /**
     * One report's own reading of its unit. Two reports in a row that agree confirm it; a single
     * one never does, so one coarse report cannot rewrite the history. Returns the confirmed unit.
     */
    @Synchronized
    fun noteUnit(detected: Double?): Double? {
        val confirmed = confirmedUnit()
        if (detected == null) return confirmed
        if (detected == confirmed) {
            setMeta(META_UNIT_VOTES, "0")
            return confirmed
        }
        val candidate = meta(META_UNIT_CANDIDATE)?.toDoubleOrNull()
        val votes = if (candidate == detected) (meta(META_UNIT_VOTES)?.toIntOrNull() ?: 0) + 1 else 1
        setMeta(META_UNIT_CANDIDATE, detected.toString())
        setMeta(META_UNIT_VOTES, votes.toString())
        if (votes < 2) return confirmed
        // The rows are in the unit applied so far. That is written down before the new unit is: without a
        // record appliedUnit() reads the confirmed unit, would take the new one for theirs, and applyUnit
        // would find nothing to convert.
        if (meta(META_UNIT_APPLIED) == null) setMeta(META_UNIT_APPLIED, appliedUnit().toString())
        setMeta(META_UNIT_SCALE, detected.toString())
        return detected
    }

    /**
     * Brings the stored history into [unit] (units per mAh) and records that it is in it, in one
     * transaction: calling it again, or from two readings at once, changes nothing. Rows are only ever
     * converted by the ratio to the unit they are already in. The last snapshot is dropped on a change,
     * so the next reading starts a fresh baseline instead of a difference across two units.
     */
    @Synchronized
    fun applyUnit(unit: Double) {
        val db = writableDatabase
        db.transaction {
            val applied = appliedUnit()
            if (unit != applied) {
                val factor = unit / applied
                // Not the days an import filled while the unit was unknown: those came in mAh (noteImportedDays).
                db.execSQL("UPDATE days SET mah = mah / ? WHERE day > ?", arrayOf<Any>(factor, meta(META_IMPORTED_UNTIL) ?: ""))
                db.execSQL("UPDATE interval_apps SET mah = mah / ?", arrayOf(factor))
                db.execSQL("UPDATE intervals SET hw_mah = hw_mah / ?", arrayOf(factor))
                db.delete("last", null, null)
                setMeta(META_UNIT_APPLIED, unit.toString())
            }
        }
    }

    /**
     * From the import, after it added rows to `days` up to [lastDay]. An export is in mAh, while this phone's
     * own rows are as reported until its unit is confirmed. So while it is not, the imported days are
     * remembered and [applyUnit] leaves them alone: dividing them by the phone's unit would empty the history
     * the user just brought over. Own rows on those same days are left too; where the report is not in mAh
     * they end as "nothing known" in dropImpossible.
     */
    @Synchronized
    fun noteImportedDays(lastDay: String) {
        if (confirmedUnit() != null) return
        val known = meta(META_IMPORTED_UNTIL)
        if (known == null || lastDay > known) setMeta(META_IMPORTED_UNTIL, lastDay)
    }

    /**
     * The unit the stored rows are in. Before 0.6.3 there was no record of it: 0.6.2 converted the rows
     * when it saved its unit, so that unit is the one they are in; without it they are as reported.
     */
    private fun appliedUnit(): Double =
        meta(META_UNIT_APPLIED)?.toDoubleOrNull() ?: confirmedUnit() ?: 1.0

    /** Sets impossible charge (above [limitMah] for one app) to nothing known, keeping CPU and wakelocks. */
    fun dropImpossible(limitMah: Double) {
        val db = writableDatabase
        db.execSQL("UPDATE days SET mah = 0 WHERE mah > ?", arrayOf(limitMah))
        db.execSQL("UPDATE interval_apps SET mah = 0 WHERE mah > ?", arrayOf(limitMah))
    }

    /** The biggest single charge stored for an app and day: tells whether old rows are in a wrong unit. */
    fun maxDayMah(): Double =
        readableDatabase.rawQuery("SELECT MAX(mah) FROM days", null).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getDouble(0) else 0.0 }

    fun clear() {
        val db = writableDatabase
        for (t in listOf("last", "days", "intervals", "interval_apps", "meta")) db.delete(t, null, null)
    }

    companion object {
        internal fun overlapShare(start: Long, end: Long, from: Long, to: Long): Double =
            if (end <= start) 0.0 else (minOf(end, to) - maxOf(start, from)).coerceAtLeast(0).toDouble() / (end - start)

        const val FILE = "background.db"
        const val META_MORNING_DAY = "morning_day"
        const val META_MORNING_TS = "morning_ts"
        const val META_UNPLUGGED = "unplugged_ts"
        private const val META_PRUNED = "pruned_ts"
        /** Apps the last report gave impossible values for (see ProParser.BROKEN_FACTOR). */
        const val META_LEFT_OUT = "left_out"
        /** Units per mAh of this phone's battery report, once confirmed (see ChargeUnit, [noteUnit]). */
        const val META_UNIT_SCALE = "unit_scale"
        /** The unit the stored rows are in (see [applyUnit]). */
        const val META_UNIT_APPLIED = "unit_applied"
        /** The last day (yyyy-MM-dd) with rows an import wrote before the unit was confirmed. */
        const val META_IMPORTED_UNTIL = "imported_until"
        const val META_UNIT_CANDIDATE = "unit_candidate"
        const val META_UNIT_VOTES = "unit_votes"

        @Volatile private var instance: BackgroundStore? = null

        fun get(context: Context): BackgroundStore =
            instance ?: synchronized(this) { instance ?: BackgroundStore(context.applicationContext).also { instance = it } }

        /** For readers: null when the feature never ran, so that asking does not open (and so create) the file. */
        fun ifExists(context: Context): BackgroundStore? = if (instance != null || context.getDatabasePath(FILE).exists()) get(context) else null
    }
}
