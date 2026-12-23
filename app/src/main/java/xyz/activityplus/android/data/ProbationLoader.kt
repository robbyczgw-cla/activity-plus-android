package xyz.activityplus.android.data

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import xyz.activityplus.android.core.ExitLog
import xyz.activityplus.android.core.ForegroundTracker
import xyz.activityplus.android.core.NewAppProbation
import xyz.activityplus.android.core.SensorLog
import xyz.activityplus.android.pro.AppOpsParser.Sensor
import xyz.activityplus.android.pro.ProShell
import java.time.Instant
import java.time.ZoneId

/**
 * Finds non-system apps installed within the last [NewAppProbation.MAX_AGE_DAYS] days and reads
 * their settled-day metrics (excluding the install day / Day 1 setup) from the existing stores.
 * Blocking; call off the main thread.
 */
object ProbationLoader {
    private const val PREFS = "probation"
    private const val KEY_DISMISSED = "dismissed"
    private const val KEY_TOLD = "told"
    private val WATCHED_SENSORS = listOf(Sensor.LOCATION, Sensor.CAMERA, Sensor.MICROPHONE)

    data class Loaded(val entries: List<NewAppProbation.Entry>, val hasProGrant: Boolean)

    /** Bumped on [dismiss] and [clear] so the UI refreshes immediately. */
    val changed = MutableStateFlow(0)

    fun dismiss(context: Context, pkg: String, installedMillis: Long) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updated = HashSet(prefs.getStringSet(KEY_DISMISSED, null).orEmpty())
        updated += NewAppProbation.dismissKey(pkg, installedMillis)
        prefs.edit().putStringSet(KEY_DISMISSED, updated).apply()
        changed.value++
    }

    /** Check-ins already sent as a notification, by [NewAppProbation.dismissKey]. */
    fun told(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_TOLD, null)?.toSet().orEmpty()

    fun markTold(context: Context, entries: List<NewAppProbation.Entry>) {
        val keys = told(context) + entries.map { NewAppProbation.dismissKey(it.pkg, it.installedMillis) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY_TOLD, keys).apply()
    }

    /** Called from Settings "Delete history". */
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        changed.value++
    }

    internal fun dismissed(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_DISMISSED, null)?.toSet().orEmpty()

    private data class Candidate(
        val pkg: String,
        val label: String,
        val uid: Int,
        val sharedUid: Boolean,
        val installedMillis: Long,
        val settledStartDay: String,
        val dayOneEndMillis: Long,
    )

    fun load(context: Context, nowMillis: Long = System.currentTimeMillis()): Loaded {
        val hasProGrant = runCatching {
            ProShell.hasComputerGrant(context) || ProShell.hasBatteryStats(context)
        }.getOrDefault(false)
        val dismissedKeys = runCatching { dismissed(context) }.getOrDefault(emptySet())
        val zone = ZoneId.systemDefault()
        val candidates = readCandidates(context, nowMillis, dismissedKeys, zone)
        if (candidates.isEmpty()) return Loaded(emptyList(), hasProGrant)

        val ready = candidates.filter { (nowMillis - it.installedMillis) / NewAppProbation.HOUR_MS >= NewAppProbation.PROBATION_HOURS }
        if (ready.isEmpty()) {
            val signals = candidates.map { NewAppProbation.AppSignals(it.pkg, it.label, it.installedMillis) }
            return Loaded(NewAppProbation.evaluate(signals, nowMillis, dismissedKeys, context.packageName), hasProGrant)
        }

        val todayStr = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toString()
        val minSettledDay = ready.minOf { it.settledStartDay }
        val minDayOneEnd = ready.minOf { it.dayOneEndMillis }
        val minInstalled = ready.minOf { it.installedMillis }
        val readyPkgs = ready.mapTo(HashSet()) { it.pkg }

        val wakeups = readWakeups(context, ready, minSettledDay, todayStr, zone)
        val bgBattery = readBackgroundBattery(context, ready, minSettledDay, todayStr)
        val sensors = readSensors(context, ready, readyPkgs, minDayOneEnd, nowMillis)
        val crashes = readCrashes(context, ready, readyPkgs, minInstalled, nowMillis)
        val interruptions = runCatching { InterruptionReader.weekCounts(context) }.getOrDefault(emptyMap())
        val bgData = readBackgroundBytesPerDay(context, ready, nowMillis)
        val usageAccess = ForegroundTracker.hasUsageAccess(context)
        val sensorLog = SensorLogStore.exists(context)
        val exitLog = Build.VERSION.SDK_INT >= 30 && ExitStore.exists(context)

        val signals = candidates.map { c ->
            val hours = (nowMillis - c.installedMillis) / NewAppProbation.HOUR_MS
            if (hours < NewAppProbation.PROBATION_HOURS) {
                NewAppProbation.AppSignals(c.pkg, c.label, c.installedMillis)
            } else {
                val wake = wakeups[c.pkg]
                val daysForNotif = ((nowMillis - c.installedMillis).toDouble() / NewAppProbation.DAY_MS)
                    .coerceIn(1.0, InterruptionReader.DAYS.toDouble())
                val notifPerDay = interruptions[c.pkg]?.times?.takeIf { it > 0 }?.let { it.toDouble() / daysForNotif }
                NewAppProbation.AppSignals(
                    pkg = c.pkg,
                    label = c.label,
                    installedMillis = c.installedMillis,
                    settledWakeupsPerDay = wake?.first,
                    settledWakelockMinPerDay = wake?.second,
                    settledBgMahPerDay = bgBattery[c.pkg],
                    bgSensorsAfterDayOne = sensors[c.pkg] ?: 0,
                    crashes = crashes[c.pkg] ?: 0,
                    notificationsPerDay = notifPerDay,
                    bgDataBytesPerDay = bgData[c.pkg],
                    measured = buildSet {
                        if (wake != null) add(NewAppProbation.Signal.WAKEUPS)
                        if (c.pkg in bgBattery) add(NewAppProbation.Signal.BATTERY)
                        if (sensorLog) add(NewAppProbation.Signal.SENSORS)
                        if (exitLog) add(NewAppProbation.Signal.CRASHES)
                        if (usageAccess) add(NewAppProbation.Signal.NOTIFICATIONS)
                        // Android counts data per uid, so an app that shares one cannot be told apart.
                        if (usageAccess && !c.sharedUid) add(NewAppProbation.Signal.DATA)
                    },
                )
            }
        }
        return Loaded(NewAppProbation.evaluate(signals, nowMillis, dismissedKeys, context.packageName), hasProGrant)
    }

    private fun readCandidates(
        context: Context,
        nowMillis: Long,
        dismissedKeys: Set<String>,
        zone: ZoneId,
    ): List<Candidate> {
        val pm = context.packageManager
        val packages = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList())
        val uidCounts = HashMap<Int, Int>()
        for (pi in packages) {
            val uid = pi.applicationInfo?.uid ?: continue
            uidCounts[uid] = (uidCounts[uid] ?: 0) + 1
        }
        val cutoff = nowMillis - NewAppProbation.MAX_AGE_DAYS * NewAppProbation.DAY_MS
        val own = context.packageName
        val out = ArrayList<Candidate>()
        for (pi in packages) {
            val ai = pi.applicationInfo ?: continue
            val isUserApp = (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 &&
                (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            if (!isUserApp) continue
            val pkg = pi.packageName ?: continue
            if (pkg == own || pkg.startsWith("#")) continue
            val installed = pi.firstInstallTime
            if (installed <= 0L || installed > nowMillis || installed < cutoff) continue
            if (NewAppProbation.dismissKey(pkg, installed) in dismissedKeys) continue
            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg)
            val installDate = Instant.ofEpochMilli(installed).atZone(zone).toLocalDate()
            out += Candidate(
                pkg = pkg,
                label = label,
                uid = ai.uid,
                sharedUid = (uidCounts[ai.uid] ?: 1) > 1,
                installedMillis = installed,
                settledStartDay = installDate.plusDays(1).toString(),
                dayOneEndMillis = installed + NewAppProbation.DAY_ONE_HOURS * NewAppProbation.HOUR_MS,
            )
        }
        return out
    }

    /** Per ready app: settled (wakeups/day, wakelock min/day) strictly after the install date. */
    private fun readWakeups(
        context: Context,
        ready: List<Candidate>,
        minSettledDay: String,
        todayStr: String,
        zone: ZoneId,
    ): Map<String, Pair<Double, Double>> = runCatching {
        val store = WakeupStore.ifExists(context) ?: return@runCatching emptyMap()
        val measured = store.measuredDays(zone)
        if (measured.isEmpty()) return@runCatching emptyMap()
        val allSeries = store.allSeries(minSettledDay, todayStr)
        val out = HashMap<String, Pair<Double, Double>>()
        for (c in ready) {
            val days = measured.filter { it >= c.settledStartDay && it < todayStr } // today is not over and would lower the average
            if (days.isEmpty()) continue
            val byDay = allSeries[c.pkg].orEmpty()
            val wakeups = days.sumOf { d -> byDay[d]?.wakeups ?: 0L }.toDouble() / days.size
            val wakelockMin = (days.sumOf { d -> byDay[d]?.wakelockMs ?: 0L } / 60_000.0) / days.size
            out[c.pkg] = wakeups to wakelockMin
        }
        out
    }.getOrDefault(emptyMap())

    /** Per ready app: settled background mAh/day strictly after the install date. */
    private fun readBackgroundBattery(
        context: Context,
        ready: List<Candidate>,
        minSettledDay: String,
        todayStr: String,
    ): Map<String, Double> = runCatching {
        val store = BackgroundStore.ifExists(context) ?: return@runCatching emptyMap()
        val measured = store.measuredDays(minSettledDay, todayStr)
        if (measured.isEmpty()) return@runCatching emptyMap()
        val out = HashMap<String, Double>()
        for (c in ready) {
            val days = measured.filter { it >= c.settledStartDay && it < todayStr } // today is not over and would lower the average
            if (days.isEmpty()) continue
            val byDay = store.series(c.pkg, c.settledStartDay, todayStr)
            out[c.pkg] = days.sumOf { d -> byDay[d] ?: 0.0 } / days.size
        }
        out
    }.getOrDefault(emptyMap())

    /** Per ready app: background location/camera/microphone uses strictly after Day 1 (+24h). */
    private fun readSensors(
        context: Context,
        ready: List<Candidate>,
        readyPkgs: Set<String>,
        minDayOneEnd: Long,
        nowMillis: Long,
    ): Map<String, Int> = runCatching {
        if (!SensorLogStore.exists(context)) return@runCatching emptyMap()
        val byPkg = SensorLogStore.get(context).accesses(minDayOneEnd, nowMillis)
            .filter { it.pkg in readyPkgs }
            .groupBy { it.pkg }
        val out = HashMap<String, Int>()
        for (c in ready) {
            val accesses = byPkg[c.pkg].orEmpty().filter { it.event.timeMillis >= c.dayOneEndMillis }
            if (accesses.isEmpty()) continue
            val appUse = SensorLog.summarize(accesses, c.dayOneEndMillis, nowMillis).firstOrNull() ?: continue
            out[c.pkg] = WATCHED_SENSORS.sumOf { appUse.sensors[it]?.background ?: 0 }
        }
        out
    }.getOrDefault(emptyMap())

    /** Per ready app: problem process exits (crashes / ANRs) since installation. */
    private fun readCrashes(
        context: Context,
        ready: List<Candidate>,
        readyPkgs: Set<String>,
        minInstalled: Long,
        nowMillis: Long,
    ): Map<String, Int> = runCatching {
        if (Build.VERSION.SDK_INT < 30 || !ExitStore.exists(context)) return@runCatching emptyMap()
        val byPkg = ExitStore.get(context).between(minInstalled, nowMillis)
            .filter { it.pkg in readyPkgs }
            .groupBy { it.pkg }
        val out = HashMap<String, Int>()
        for (c in ready) {
            out[c.pkg] = byPkg[c.pkg].orEmpty().count {
                it.timestamp >= c.installedMillis && ExitLog.classify(it) == ExitLog.Category.PROBLEM
            }
        }
        out
    }.getOrDefault(emptyMap())

    /**
     * Per ready app: background bytes per settled day (Wi-Fi + mobile in STATE_DEFAULT), grouped
     * by settled start day so apps installed on the same day share one NetworkStatsManager query.
     */
    @Suppress("DEPRECATION")
    private fun readBackgroundBytesPerDay(
        context: Context,
        ready: List<Candidate>,
        nowMillis: Long,
    ): Map<String, Double> = runCatching {
        if (!ForegroundTracker.hasUsageAccess(context)) return@runCatching emptyMap()
        val netStats = context.getSystemService(NetworkStatsManager::class.java) ?: return@runCatching emptyMap()
        val out = HashMap<String, Double>()
        // Group by install-day + 1 so batch installs share a single pass over NetworkStats.
        val byDay = ready.filter { !it.sharedUid }.groupBy { it.settledStartDay }
        for ((_, group) in byDay) {
            val from = group.maxOf { it.dayOneEndMillis }.coerceAtMost(nowMillis)
            val spanDays = ((nowMillis - from).toDouble() / NewAppProbation.DAY_MS).coerceAtLeast(1.0)
            val wantedUids = group.mapTo(HashSet()) { it.uid }
            val byUid = HashMap<Int, Long>()
            for (type in listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
                val summary = runCatching { netStats.querySummary(type, null, from, nowMillis) }.getOrNull() ?: continue
                summary.use {
                    val b = NetworkStats.Bucket()
                    while (summary.hasNextBucket()) {
                        summary.getNextBucket(b)
                        if (b.uid in wantedUids && b.state == NetworkStats.Bucket.STATE_DEFAULT) {
                            byUid[b.uid] = (byUid[b.uid] ?: 0L) + b.rxBytes + b.txBytes
                        }
                    }
                }
            }
            for (c in group) {
                val bytes = byUid[c.uid] ?: continue
                out[c.pkg] = bytes.toDouble() / spanDays
            }
        }
        out
    }.getOrDefault(emptyMap())
}
