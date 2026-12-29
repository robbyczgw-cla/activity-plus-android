package xyz.activityplus.android.core

import java.time.Instant
import java.time.ZoneId

/**
 * Splits battery drain across apps. Android does not give apps per-app battery figures, so this
 * measures instead: while the screen is on, the power drawn each tick goes to the app on screen;
 * while it is off, the fuel gauge's drop between screen off and on goes to [SCREEN_OFF].
 * It is an estimate: background work of other apps during screen-on time counts toward the app on screen.
 */
class DrainTracker(private val maxTickSeconds: Double = 30.0) {
    private var lastTick: Long? = null
    private val pending = HashMap<String, HashMap<String, DoubleArray>>()
    private var offBaseline: Baseline? = null

    private data class Baseline(val time: Long, val chargeMah: Double?, val level: Double, val voltage: Double)

    /** Called every sample. [powerMw] is negative while discharging. */
    @Synchronized
    fun onTick(now: Long, screenOn: Boolean, discharging: Boolean, powerMw: Double?, foreground: String?) {
        val prev = lastTick
        lastTick = now
        if (prev == null || !screenOn || !discharging || powerMw == null || powerMw >= 0) return
        // A long gap means the phone slept; that time belongs to the screen-off measurement.
        val seconds = ((now - prev) / 1000.0).coerceAtMost(maxTickSeconds)
        if (seconds <= 0) return
        add(day(now), foreground ?: SCREEN_ON_OTHER, -powerMw * seconds / 3600.0, seconds)
    }

    @Synchronized
    fun onScreenOff(now: Long, chargeMah: Double?, level: Double, voltage: Double, discharging: Boolean) {
        offBaseline = if (discharging) Baseline(now, chargeMah, level, voltage) else null
    }

    /** Plugging in or out during screen off spoils the measurement. */
    @Synchronized
    fun onPowerChanged() {
        offBaseline = null
    }

    @Synchronized
    fun onScreenOn(now: Long, chargeMah: Double?, level: Double, voltage: Double, discharging: Boolean, capacityMah: Double?) {
        val base = offBaseline ?: return
        offBaseline = null
        lastTick = now
        if (!discharging) return
        val seconds = (now - base.time) / 1000.0
        if (seconds < 60) return
        val usedMah = if (base.chargeMah != null && chargeMah != null) {
            base.chargeMah - chargeMah
        } else if (capacityMah != null) {
            (base.level - level) * capacityMah
        } else return
        if (usedMah <= 0) return
        val volts = (base.voltage + voltage) / 2
        val zone = ZoneId.systemDefault()
        var cursor = base.time
        while (cursor < now) {
            val date = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
            val end = minOf(now, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            val part = (end - cursor) / 1000.0
            add(date.toString(), SCREEN_OFF, usedMah * volts * part / seconds, part)
            cursor = end
        }
    }

    private fun day(now: Long) = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    private fun add(day: String, key: String, mwh: Double, seconds: Double) {
        val v = pending.getOrPut(day) { HashMap() }.getOrPut(key) { DoubleArray(2) }
        v[0] += mwh
        v[1] += seconds
    }

    @Synchronized
    fun drainByDay(): Map<String, Map<String, Pair<Double, Double>>> {
        val out = pending.mapValues { (_, values) -> values.mapValues { it.value[0] to it.value[1] } }
        pending.clear()
        return out
    }

    /** A failed minute transaction rolled back. Retain any measurements taken during the write too. */
    @Synchronized
    fun restore(measured: Map<String, Map<String, Pair<Double, Double>>>) {
        for ((day, values) in measured) {
            for ((pkg, value) in values) add(day, pkg, value.first, value.second)
        }
    }

    /** Combined totals, for callers that do not need the day breakdown. */
    @Synchronized
    fun drain(): Map<String, Pair<Double, Double>> {
        val out = HashMap<String, Pair<Double, Double>>()
        for (values in drainByDay().values) for ((key, value) in values) {
            val old = out[key] ?: (0.0 to 0.0)
            out[key] = (old.first + value.first) to (old.second + value.second)
        }
        return out
    }

    companion object {
        const val SCREEN_OFF = "#screen_off"
        const val SCREEN_ON_OTHER = "#screen_on"
    }
}
