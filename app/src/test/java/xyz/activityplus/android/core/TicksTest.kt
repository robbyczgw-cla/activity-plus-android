package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TicksTest {
    private fun check(expected: List<Double>, lo: Double, hi: Double) {
        val got = Ticks.between(lo, hi)
        assertEquals("$lo..$hi gave $got", expected.size, got.size)
        expected.zip(got).forEach { (e, g) -> assertEquals(e, g, 1e-9) }
    }

    @Test fun aShareIsSplitAtTheQuarters() = check(listOf(0.25, 0.5, 0.75), 0.0, 1.0)

    @Test fun wattsGetWholeNumbers() = check(listOf(1000.0, 2000.0, 3000.0), 0.0, 3900.0)

    @Test fun aRangeThatDoesNotStartAtZero() = check(listOf(25.0, 30.0, 35.0), 23.0, 38.0)

    @Test fun rangesWithoutHeightHaveNoLines() {
        assertEquals(emptyList<Double>(), Ticks.between(5.0, 5.0))
        assertEquals(emptyList<Double>(), Ticks.between(5.0, 1.0))
        assertEquals(emptyList<Double>(), Ticks.between(0.0, Double.NaN))
        assertEquals(emptyList<Double>(), Ticks.between(0.0, Double.POSITIVE_INFINITY))
    }

    @Test fun anyRangeGetsOneToThreeLinesInsideIt() {
        var hi = 0.003
        while (hi < 1e10) {
            for (lo in listOf(0.0, hi * 0.4, hi * 0.9)) {
                val t = Ticks.between(lo, hi)
                assertTrue("$lo..$hi gave $t", t.size in 1..3 && t.all { it > lo && it < hi })
            }
            hi *= 1.37
        }
    }
}
