package xyz.activityplus.android.ui.screens

import xyz.activityplus.android.core.HistoryEvents
import xyz.activityplus.android.core.Thermal
import xyz.activityplus.android.data.HistoryStore.Row
import kotlin.math.abs
import kotlin.math.roundToInt

/** Both slider handles indicate an included minute. Events later in the last minute belong to it too. */
internal data class HistorySpan(val first: Long, val last: Long) {
    val until = last + MINUTE
    val minutes = ((until - first) / MINUTE).toInt()
    val count = HistoryEvents.bucketCount(first, until)
    val offsets get() = 0f..(minutes - 1).toFloat()

    fun offsetsOf(span: HistorySpan) =
        ((span.first - first) / MINUTE).toFloat()..((span.last - first) / MINUTE).toFloat()

    fun select(offsets: ClosedFloatingPointRange<Float>): HistorySpan {
        if (minutes <= 2) return this
        // Keep at least two points for the chart even when the handles touch.
        val a = offsets.start.roundToInt().coerceIn(0, minutes - 2)
        val b = offsets.endInclusive.roundToInt().coerceIn(a + 1, minutes - 1)
        return HistorySpan(first + a * MINUTE, first + b * MINUTE)
    }

    operator fun contains(time: Long) = time >= first && time < until

    companion object {
        const val MINUTE = 60_000L
    }
}

internal data class HistoryPoint(val start: Long, val value: Double?, val app: String?, val charging: Boolean)

/** One zoom level. The chart and event markers use buckets, the readout uses original minute rows. */
internal data class HistorySlice(
    val span: HistorySpan,
    val metric: HistoryMetric,
    val points: List<HistoryPoint>,
    val average: Double?,
    val peak: Double?,
    val first: Row?,
    val last: Row?,
    val missing: Int,
    val screenMinutes: Int,
    val chargingMinutes: Int,
    val throttledMinutes: Int,
    val hottest: Row?,
    val topApp: String?,
    val topMinutes: Int,
) {
    companion object {
        /** Input sorted by time, one sample per recorded minute. No interpolation across gaps. */
        fun read(rows: List<Row>, span: HistorySpan, metric: HistoryMetric): HistorySlice {
            val groups = List(span.count) { Group() }
            val apps = mutableMapOf<String, Int>()
            var first: Row? = null
            var last: Row? = null
            var hottest: Row? = null
            var screen = 0
            var charging = 0
            var throttled = 0
            var missing = span.minutes
            var peak: Double? = null
            var total = 0.0
            var n = 0
            for (r in rows) {
                if (r.ts < span.first) continue
                if (r.ts >= span.until) break
                val g = groups[HistoryEvents.bucketOf(r.ts, span.first, span.until, span.count)]
                if (first == null) first = r
                last = r
                missing--
                if (r.screenOn) {
                    screen++
                    r.fgPkg?.takeIf { it.isNotBlank() }?.let {
                        apps[it] = (apps[it] ?: 0) + 1
                        g.apps[it] = (g.apps[it] ?: 0) + 1
                    }
                }
                if (r.charging) {
                    charging++
                    g.charging = true
                }
                if (r.thermal >= Thermal.THROTTLING.ordinal) throttled++
                // Android's missing temperature extra and a null imported reading both become 0.
                val temp = r.tempC.takeIf { it.isFinite() && it != 0.0 }
                if (temp != null && (hottest == null || temp > hottest.tempC)) hottest = r
                val value = when (metric) {
                    HistoryMetric.LEVEL -> r.level
                    HistoryMetric.POWER -> r.powerMw?.let { abs(it) }
                    HistoryMetric.TEMPERATURE -> temp
                    HistoryMetric.MEMORY -> r.memUsed
                    HistoryMetric.NETWORK -> r.rxBps + r.txBps
                    HistoryMetric.CLOCK -> r.clock
                } ?: continue
                if (!value.isFinite()) continue
                total += value
                n++
                if (peak == null || value > peak) peak = value
                g.sum += value
                g.n++
            }
            val points = groups.mapIndexed { i, g ->
                HistoryPoint(
                    span.first + i * (span.until - span.first) / span.count,
                    if (g.n == 0) null else g.sum / g.n,
                    g.apps.maxByOrNull { it.value }?.key, g.charging,
                )
            }
            val top = apps.maxByOrNull { it.value }
            return HistorySlice(
                span, metric, points, if (n == 0) null else total / n, peak, first, last,
                missing.coerceAtLeast(0), screen, charging, throttled, hottest,
                top?.key, top?.value ?: 0,
            )
        }
    }

    private class Group {
        var sum = 0.0
        var n = 0
        var charging = false
        val apps = mutableMapOf<String, Int>()
    }
}
