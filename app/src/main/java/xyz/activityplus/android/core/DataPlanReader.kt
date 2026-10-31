package xyz.activityplus.android.core

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.telephony.TelephonyManager

/** Android's mobile counters, kept separate from Wi-Fi and from failures to read them. */
@Suppress("DEPRECATION")
class DataPlanReader(private val context: Context) {
    data class App(val label: String, val bytes: Long, val background: Long)
    data class Reading(val used: Long, val completed: Long, val apps: List<App>)
    private val stats = context.getSystemService(NetworkStatsManager::class.java)

    fun noSim(): Boolean {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return true
        return runCatching { context.getSystemService(TelephonyManager::class.java).simState == TelephonyManager.SIM_STATE_ABSENT }.getOrDefault(false)
    }

    fun total(start: Long, end: Long): Long? = try {
        stats.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, start, end).let { it.rxBytes + it.txBytes }
    } catch (_: Exception) { null }

    fun read(start: Long, today: Long, now: Long): Reading? {
        return try {
        fun total(end: Long): Long = if (end <= start) 0 else stats.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, start, end).let { it.rxBytes + it.txBytes }
        val used = total(now)
        val completed = total(today)
        val byUid = mutableMapOf<Int, Pair<Long, Long>>()
        val summary = stats.querySummary(ConnectivityManager.TYPE_MOBILE, null, start, now) ?: return null
        try {
            val b = NetworkStats.Bucket()
            while (summary.hasNextBucket()) {
                summary.getNextBucket(b)
                val bytes = b.rxBytes + b.txBytes
                val old = byUid[b.uid] ?: (0L to 0L)
                byUid[b.uid] = old.first + bytes to old.second + if (b.state == NetworkStats.Bucket.STATE_DEFAULT) bytes else 0L
            }
        } finally { summary.close() }
        val pm = context.packageManager
        // Several system UIDs share one label; one row each would read as the same app listed twice.
        val apps = byUid.entries.groupBy({ (uid, _) ->
            val packages = pm.getPackagesForUid(uid).orEmpty()
            val label = if (packages.size == 1) runCatching { pm.getApplicationLabel(pm.getApplicationInfo(packages[0], 0)).toString() }.getOrNull() else null
            label ?: context.getString(xyz.activityplus.android.R.string.row_system)
        }, { it.value }).map { (label, values) ->
            App(label, values.sumOf { it.first }, values.sumOf { it.second })
        }.filter { it.bytes > 0 }.sortedByDescending { it.bytes }.take(5)
        Reading(used, completed, apps)
        } catch (_: Exception) { null }
    }
}
