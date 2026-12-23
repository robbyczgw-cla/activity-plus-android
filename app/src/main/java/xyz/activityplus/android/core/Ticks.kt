package xyz.activityplus.android.core

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Round values for the grid lines of a chart, so its scale can be read: 2, 4, 6 and not 1.83, 3.66, 5.49. */
object Ticks {
    /**
     * At most [most] multiples of 1, 2, 2.5 or 5 times a power of ten that lie inside [lo]..[hi]. The
     * edges stay free: a line within 6 % of them would lie on the baseline or be cut at the top.
     */
    fun between(lo: Double, hi: Double, most: Int = 3): List<Double> {
        val span = hi - lo
        if (most < 1 || !span.isFinite() || span <= 0.0) return emptyList()
        val from = lo + span * EDGE
        val to = hi - span * EDGE
        var power = 10.0.pow(floor(log10(span)) - 1)
        repeat(4) {
            for (m in STEPS) {
                val step = m * power
                val first = ceil(from / step - 1e-9).toLong()
                val last = floor(to / step + 1e-9).toLong()
                if (last - first + 1 in 1..most) return (first..last).map { it * step }
                // Coarser steps can only miss the range altogether from here on.
                if (last < first) return emptyList()
            }
            power *= 10
        }
        return emptyList()
    }

    private const val EDGE = 0.06
    private val STEPS = doubleArrayOf(1.0, 2.0, 2.5, 5.0)
}
