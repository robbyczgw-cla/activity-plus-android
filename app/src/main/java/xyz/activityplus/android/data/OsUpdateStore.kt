package xyz.activityplus.android.data

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Build
import androidx.core.database.sqlite.transaction
import xyz.activityplus.android.core.OsUpdate

/**
 * Remembers the last seen Android system build and every detected OS update (Android version,
 * security patch, system build, or Google Play system update) for 180 days. Everything stays on
 * the phone in its own small SQLite file.
 */
class OsUpdateStore private constructor(context: Context) : SQLiteOpenHelper(context, FILE, null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE state(
                id INTEGER PRIMARY KEY,
                fingerprint TEXT,
                release TEXT,
                patch TEXT,
                build_id TEXT,
                play_system INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE events(
                ts INTEGER PRIMARY KEY,
                kind TEXT NOT NULL,
                old_val TEXT,
                new_val TEXT NOT NULL,
                fingerprint TEXT NOT NULL,
                release TEXT NOT NULL,
                patch TEXT NOT NULL,
                build_id TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /**
     * Checks [current] against the last stored build state, records a new [OsUpdate.Event] if
     * anything changed, updates the baseline state, and prunes events older than 180 days.
     */
    @Synchronized
    fun recordIfChanged(current: OsUpdate.BuildInfo, nowMillis: Long = System.currentTimeMillis()): OsUpdate.Event? {
        val previous = readState()
        val event = OsUpdate.detect(previous, current, nowMillis)
        val cutoff = nowMillis - KEEP_DAYS * DAY_MS
        val db = writableDatabase
        if (previous == null || previous != current || event != null) {
            db.transaction {
                db.insertWithOnConflict("state", null, ContentValues().apply {
                    put("id", STATE_ROW_ID)
                    put("fingerprint", current.fingerprint)
                    put("release", current.release)
                    put("patch", current.securityPatch)
                    put("build_id", current.buildId)
                    if (current.playSystemCode != null) put("play_system", current.playSystemCode) else putNull("play_system")
                }, SQLiteDatabase.CONFLICT_REPLACE)
                if (event != null) {
                    db.insertWithOnConflict("events", null, ContentValues().apply {
                        put("ts", event.timeMillis)
                        put("kind", event.kind.name)
                        if (event.oldValue != null) put("old_val", event.oldValue) else putNull("old_val")
                        put("new_val", event.newValue)
                        put("fingerprint", event.fingerprint)
                        put("release", event.release)
                        put("patch", event.securityPatch)
                        put("build_id", event.buildId)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
                db.delete("events", "ts < ?", arrayOf(cutoff.toString()))
            }
        } else {
            db.delete("events", "ts < ?", arrayOf(cutoff.toString()))
        }
        return event
    }

    /** Most recent OS update event at or after [sinceMillis], or null if none. */
    @Synchronized
    fun latest(sinceMillis: Long): OsUpdate.Event? =
        query("ts >= ?", arrayOf(sinceMillis.toString()), "ts DESC LIMIT 1").firstOrNull()

    /** OS update events in [fromMillis]..[toMillis], oldest first. */
    @Synchronized
    fun between(fromMillis: Long, toMillis: Long): List<OsUpdate.Event> =
        query("ts >= ? AND ts <= ?", arrayOf(fromMillis.toString(), toMillis.toString()), "ts")

    @Synchronized
    fun clear() {
        val db = writableDatabase
        db.delete("events", null, null)
        db.delete("state", null, null)
    }

    private fun readState(): OsUpdate.BuildInfo? =
        readableDatabase.rawQuery(
            "SELECT fingerprint, release, patch, build_id, play_system FROM state WHERE id = ?",
            arrayOf(STATE_ROW_ID.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return null
            OsUpdate.BuildInfo(
                fingerprint = if (c.isNull(0)) "" else c.getString(0),
                release = if (c.isNull(1)) "" else c.getString(1),
                securityPatch = if (c.isNull(2)) "" else c.getString(2),
                buildId = if (c.isNull(3)) "" else c.getString(3),
                playSystemCode = if (c.isNull(4)) null else c.getLong(4),
            )
        }

    private fun query(where: String, args: Array<String>, order: String): List<OsUpdate.Event> {
        val out = ArrayList<OsUpdate.Event>()
        readableDatabase.rawQuery(
            "SELECT ts, kind, old_val, new_val, fingerprint, release, patch, build_id FROM events WHERE $where ORDER BY $order",
            args,
        ).use { c ->
            while (c.moveToNext()) {
                val kind = runCatching { OsUpdate.Kind.valueOf(c.getString(1)) }.getOrNull() ?: continue
                out += OsUpdate.Event(
                    timeMillis = c.getLong(0),
                    kind = kind,
                    oldValue = if (c.isNull(2)) null else c.getString(2),
                    newValue = c.getString(3),
                    fingerprint = c.getString(4),
                    release = c.getString(5),
                    securityPatch = c.getString(6),
                    buildId = c.getString(7),
                )
            }
        }
        return out
    }

    companion object {
        const val FILE = "os_updates.db"
        private const val STATE_ROW_ID = 1
        private const val KEEP_DAYS = 180L
        private const val DAY_MS = 86_400_000L
        private const val MODULE_METADATA_PKG = "com.google.android.modulemetadata"

        @Volatile private var instance: OsUpdateStore? = null

        fun exists(context: Context): Boolean = instance != null || context.getDatabasePath(FILE).exists()

        /** For readers: null before anything was recorded, so asking does not open (and create) the file. */
        fun ifExists(context: Context): OsUpdateStore? = if (exists(context)) get(context) else null

        fun get(context: Context): OsUpdateStore =
            instance ?: synchronized(this) { instance ?: OsUpdateStore(context.applicationContext).also { instance = it } }

        /** Reads the phone's current Android build identifiers and Google Play system module version. */
        fun currentBuild(context: Context): OsUpdate.BuildInfo {
            val playSystemCode = runCatching {
                val pm = context.packageManager
                val info = if (Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageInfo(MODULE_METADATA_PKG, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(MODULE_METADATA_PKG, 0)
                }
                info.longVersionCode
            }.getOrNull()
            return OsUpdate.BuildInfo(
                fingerprint = Build.FINGERPRINT.orEmpty(),
                release = Build.VERSION.RELEASE.orEmpty(),
                securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
                buildId = Build.ID.orEmpty(),
                playSystemCode = playSystemCode,
            )
        }
    }
}
