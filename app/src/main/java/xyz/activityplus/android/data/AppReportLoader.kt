package xyz.activityplus.android.data

import android.content.Context
import android.os.Build
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.core.AppReport
import xyz.activityplus.android.core.AppReport.Input
import xyz.activityplus.android.core.AppReport.Measure
import xyz.activityplus.android.core.AppReport.Missing
import xyz.activityplus.android.core.ExitLog
import xyz.activityplus.android.core.ForegroundTracker
import xyz.activityplus.android.core.Interrupters
import xyz.activityplus.android.core.SensorLog
import xyz.activityplus.android.core.StorageGrowth
import xyz.activityplus.android.core.UsageCost
import xyz.activityplus.android.pro.AppOpsParser.Sensor
import xyz.activityplus.android.pro.BackgroundSchedule
import xyz.activityplus.android.pro.ProShell
import xyz.activityplus.android.service.BackgroundSampler
import xyz.activityplus.android.service.ExitLogSampler
import java.time.LocalDate
import java.time.ZoneId

/**
 * Everything the report card compares, for all apps at once: one pass over each store for the last
 * 7 days. Blocking; call it off the main thread. Kept for a few minutes, so opening one app after
 * another does not read the stores again.
 */
object AppReportLoader {
    class Loaded(
        val inputs: Map<Measure, Input>,
        /** The user's apps: the ones with a launcher entry Android lists in the usage stats. */
        val population: Set<String>,
        /** mWh of a full battery, for "%/h"; null when the live monitor has not read the capacity. */
        val batteryMwh: Double?,
        /** Days the storage growth spans, when it is known. */
        val growthDays: Double?,
        /** Per app the sensors it used in the background, for the wording. */
        val sensors: Map<String, List<Sensor>>,
    ) {
        fun card(pkg: String) = AppReport.card(pkg, inputs, population)
    }

    private data class Key(val day: String, val access: Boolean, val grant: Boolean, val counters: Boolean, val background: Boolean)

    private const val KEEP_MS = 5 * 60_000L
    @Volatile private var cached: Triple<Key, Long, Loaded>? = null

    fun forget() {
        cached = null
    }

    fun load(context: Context, now: Long = System.currentTimeMillis()): Loaded {
        val key = Key(
            ActivityPlusApp.dayKey(now), ForegroundTracker.hasUsageAccess(context), ProShell.hasComputerGrant(context),
            ProShell.hasBatteryStats(context), BackgroundSampler.enabled(context),
        )
        cached?.takeIf { it.first == key && now - it.second in 0 until KEEP_MS }?.let { return it.third }
        return read(context, key, now).also { cached = Triple(key, now, it) }
    }

    private fun read(context: Context, key: Key, now: Long): Loaded {
        val app = ActivityPlusApp.instance
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val days = BackgroundSchedule.lastDays(today, AppReport.DAYS)
        val fromMillis = now - AppReport.DAYS * 86_400_000L
        val inputs = HashMap<Measure, Input>()

        if (!key.access) {
            // Without usage access no other app is visible at all; every category says the same.
            return Loaded(AppReport.unavailable(Missing.NO_USAGE_ACCESS), emptySet(), null, null, emptyMap())
        }

        // Storage: the daily snapshots when there are some (sizes and growth), else Android's sizes now.
        val snapshots = runCatching { StorageGrowthStore.get(context).apps(today.minusDays(AppReport.DAYS + 1L)) }.getOrDefault(emptyList())
        // Interrupting notifications ride along the same pass over the usage events.
        val counter = Interrupters.Counter(fromMillis, ActivityPlusApp::dayKey, excludePackage = context.packageName)
        val usage = app.usage.read(fromMillis, now, withStorage = snapshots.isEmpty(), interruptions = counter)
        val population = usage.filter { !it.system && !it.pkg.startsWith("#") }.map { it.pkg }.toSet()

        inputs[Measure.BACKGROUND_BYTES] = Input.Values(usage.associate { it.pkg to it.backgroundBytes.toDouble() / AppReport.DAYS }, absentIsZero = true)

        // Battery on screen, per hour: from the live status' own measurement, apps with enough minutes only.
        val energy = runCatching { app.history.energy(days.first(), days.last()) }.getOrDefault(emptyList())
        inputs[Measure.SCREEN_POWER] = if (energy.none { it.seconds > 0 }) Input.Unavailable(Missing.NOT_RECORDED_YET)
        else Input.Values(
            energy.filter { it.mwh > 0 && it.seconds >= UsageCost.MIN_SECONDS }.associate { it.pkg to it.mwh / (it.seconds / 3600) },
            absentIsZero = false, absent = Missing.TOO_LITTLE_USE,
        )

        inputs[Measure.BACKGROUND_MAH] = runCatching { background(context, key, days) }.getOrDefault(Input.Unavailable(Missing.NOT_RECORDED_YET))
        runCatching { wakeups(context, key, days, zone) }
            .getOrDefault(Input.Unavailable(Missing.NOT_RECORDED_YET) to Input.Unavailable(Missing.NOT_RECORDED_YET))
            .let { (w, l) -> inputs[Measure.WAKEUPS] = w; inputs[Measure.WAKELOCK] = l }
        inputs[Measure.PROBLEM_EXITS] = runCatching { exits(context, now) }.getOrDefault(Input.Unavailable(Missing.NOT_RECORDED_YET))
        val sensors = HashMap<String, List<Sensor>>()
        inputs[Measure.SENSOR_BACKGROUND] = runCatching { sensorUse(context, key, fromMillis, now, sensors) }.getOrDefault(Input.Unavailable(Missing.NOT_RECORDED_YET))

        var growthDays: Double? = null
        if (snapshots.isEmpty()) {
            // Without the cache, like the daily snapshots: Android empties it on its own.
            val sizes = usage.filter { it.appBytes != null }.associate {
                it.pkg to ((it.appBytes ?: 0) + ((it.dataBytes ?: 0) - (it.cacheBytes ?: 0)).coerceAtLeast(0)).toDouble()
            }
            inputs[Measure.STORAGE_SIZE] = if (sizes.isEmpty()) Input.Unavailable(Missing.NOT_RECORDED_YET) else Input.Values(sizes, absentIsZero = false)
            inputs[Measure.STORAGE_GROWTH] = Input.Unavailable(Missing.TOO_FEW_DAYS, 0)
        } else {
            val latest = snapshots.maxBy { it.timeMillis }
            inputs[Measure.STORAGE_SIZE] = Input.Values(latest.apps.mapValues { it.value.sizeBytes.toDouble() }, absentIsZero = false)
            // A fresh install grows by its whole size: that is no growth, so new apps are left out.
            val growth = StorageGrowth.growth(snapshots, AppReport.DAYS).filter { !it.isNew }
            val span = growth.firstOrNull()?.spanDays ?: 0.0
            inputs[Measure.STORAGE_GROWTH] = if (span < 1.0) Input.Unavailable(Missing.TOO_FEW_DAYS, snapshots.size.coerceAtMost(AppReport.MIN_DAYS - 1))
            else Input.Values(growth.associate { it.pkg to it.growthBytes.toDouble() }, absentIsZero = false, absent = Missing.NEW_APP).also { growthDays = span }
        }

        inputs[Measure.INTERRUPTIONS] = interruptions(counter.result())

        return Loaded(inputs, population, batteryMwh(), growthDays, sensors)
    }

    /**
     * Per day over the week. No event at all on several days of use most likely means the phone does not
     * report them (see the Apps card): then the category stays out instead of giving every app an A.
     */
    private fun interruptions(tally: Interrupters.Tally): Input = when {
        tally.events > 0 -> Input.Values(tally.total().associate { it.pkg to it.times.toDouble() / AppReport.DAYS }, absentIsZero = true)
        tally.usedDays < AppReport.MIN_DAYS -> Input.Unavailable(Missing.TOO_FEW_DAYS, tally.usedDays)
        else -> Input.Unavailable(Missing.NOT_CONNECTED)
    }

    private fun batteryMwh(): Double? =
        ActivityPlusApp.instance.monitor.latest.value?.battery?.let { b -> b.capacityMah?.let { it * b.voltageV } }?.takeIf { it > 0 }

    private fun background(context: Context, key: Key, days: List<String>): Input {
        if (!key.grant) return Input.Unavailable(Missing.NEEDS_GRANT)
        if (!key.background) return Input.Unavailable(Missing.TURNED_OFF)
        val store = BackgroundStore.ifExists(context) ?: return Input.Unavailable(Missing.NOT_RECORDED_YET)
        val measured = store.measuredDays(days.first(), days.last()).size
        if (measured < AppReport.MIN_DAYS) return Input.Unavailable(Missing.TOO_FEW_DAYS, measured)
        return Input.Values(store.range(days.first(), days.last()).associate { it.pkg to it.mah / measured }, absentIsZero = true)
    }

    /** Wakeups and wakelock seconds per measured day. */
    private fun wakeups(context: Context, key: Key, days: List<String>, zone: ZoneId): Pair<Input, Input> {
        fun both(i: Input) = i to i
        if (!key.counters) return both(Input.Unavailable(Missing.NEEDS_GRANT))
        val store = WakeupStore.ifExists(context) ?: return both(Input.Unavailable(Missing.NOT_RECORDED_YET))
        val measured = store.measuredDays(zone).count { it in days }
        if (measured < AppReport.MIN_DAYS) return both(Input.Unavailable(Missing.TOO_FEW_DAYS, measured))
        val series = store.allSeries(days.first(), days.last())
        val wake = series.mapValues { (_, byDay) -> byDay.values.sumOf { it.wakeups }.toDouble() / measured }
        val awake = series.mapValues { (_, byDay) -> byDay.values.sumOf { it.wakelockMs } / 1000.0 / measured }
        return Input.Values(wake, absentIsZero = true) to Input.Values(awake, absentIsZero = true)
    }

    /** Crashes and freezes in the 7 days; every app with any exit on record counts as one with data. */
    private fun exits(context: Context, now: Long): Input {
        if (Build.VERSION.SDK_INT < 30) return Input.Unavailable(Missing.NOT_SUPPORTED)
        if (!ExitLogSampler.hasGrant(context)) return Input.Unavailable(Missing.NEEDS_GRANT)
        if (!ExitStore.exists(context)) return Input.Unavailable(Missing.NOT_RECORDED_YET)
        val counts = ExitStore.get(context).recent(now).groupBy { it.pkg }
            .mapValues { (_, list) -> list.count { ExitLog.classify(it) == ExitLog.Category.PROBLEM }.toDouble() }
        return Input.Values(counts, absentIsZero = true)
    }

    private val WATCHED = listOf(Sensor.LOCATION, Sensor.CAMERA, Sensor.MICROPHONE)

    private fun sensorUse(context: Context, key: Key, from: Long, now: Long, sensors: MutableMap<String, List<Sensor>>): Input {
        if (!key.grant) return Input.Unavailable(Missing.NEEDS_GRANT)
        if (!SensorLogStore.exists(context)) return Input.Unavailable(Missing.NOT_RECORDED_YET)
        val store = SensorLogStore.get(context)
        // Before the first report the log holds only what Android still remembered: too little to compare.
        val since = store.meta(SensorLogStore.META_SINCE)?.toLongOrNull() ?: return Input.Unavailable(Missing.NOT_RECORDED_YET)
        val loggedDays = ((now - since) / 86_400_000L).toInt()
        if (loggedDays < AppReport.MIN_DAYS) return Input.Unavailable(Missing.TOO_FEW_DAYS, loggedDays)
        val uses = SensorLog.summarize(store.accesses(from, now), from, now)
        for (u in uses) {
            val bg = SensorLog.ORDER.filter { it in WATCHED && (u.sensors[it]?.background ?: 0) > 0 }
            if (bg.isNotEmpty()) sensors[u.pkg] = bg
        }
        return Input.Values(
            uses.associate { u -> u.pkg to WATCHED.sumOf { u.sensors[it]?.background ?: 0 }.toDouble() },
            absentIsZero = true,
        )
    }
}
