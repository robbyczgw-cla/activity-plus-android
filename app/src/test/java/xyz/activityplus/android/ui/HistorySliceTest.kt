package xyz.activityplus.android.ui

import org.junit.Assert.*
import org.junit.Test
import xyz.activityplus.android.core.HistoryEvents
import xyz.activityplus.android.core.ThermalStatus
import xyz.activityplus.android.data.HistoryStore.Row
import xyz.activityplus.android.ui.screens.HistoryMetric
import xyz.activityplus.android.ui.screens.HistorySlice
import xyz.activityplus.android.ui.screens.HistorySpan

class HistorySliceTest {
    private val minute = HistorySpan.MINUTE
    private val range = HistorySpan(minute * 10, minute * 20)

    private fun row(
        at: Int, level: Double = 0.6, charging: Boolean = false, power: Double? = -500.0,
        temp: Double = 23.0, screen: Boolean = true, pkg: String? = "xyz.app",
        thermal: ThermalStatus = ThermalStatus.NONE,
    ) = Row(at * minute, level, power, temp, charging, 0.3, 10.0, 20.0, null, thermal.ordinal, screen, pkg)

    @Test fun sliderIsRelativeToThePlotAndCoversTheLastMinute() {
        assertEquals(range, range.select(range.offsets))
        assertEquals(HistorySpan(19 * minute, 20 * minute), range.select(10f..10f))
        assertEquals(HistorySpan(10 * minute, 11 * minute), range.select(0f..0f))
        val zoom = range.select(1.7f..5.4f)
        assertEquals(2f..5f, range.offsetsOf(zoom))
        assertEquals(HistorySpan(12 * minute, 15 * minute), zoom)
        assertEquals(4, zoom.minutes)
        assertFalse(12 * minute - 1 in zoom)
        assertTrue(12 * minute in zoom)
        assertTrue(16 * minute - 1 in zoom)
        assertFalse(16 * minute in zoom)
        assertEquals(3, HistoryEvents.bucketOf(16 * minute - 1, zoom.first, zoom.until, zoom.count))
    }

    @Test fun countsOnlyRecordedMinutesAndKeepsTheActualBatteryEndpointsWhileCharging() {
        val slice = HistorySlice.read(
            listOf(
                row(9, temp = 44.0, level = 0.4),
                row(11, level = 0.49, pkg = null),
                row(13, charging = true, screen = false, pkg = "xyz.background"),
                row(14, charging = true, screen = false, pkg = "xyz.background"),
                row(15, charging = true, temp = 39.0, thermal = ThermalStatus.MODERATE),
                row(19, level = 0.78, thermal = ThermalStatus.SEVERE),
                row(21, level = 0.9),
            ), range, HistoryMetric.LEVEL,
        )
        assertEquals(6, slice.missing)
        assertEquals(3, slice.screenMinutes)
        assertEquals(3, slice.chargingMinutes)
        assertEquals(2, slice.throttledMinutes)
        assertEquals("xyz.app", slice.topApp)
        assertEquals(2, slice.topMinutes)
        assertEquals(0.49, slice.first!!.level, 0.0)
        assertEquals(0.78, slice.last!!.level, 0.0)
        assertEquals(15 * minute, slice.hottest!!.ts)
        assertNull(slice.points[0].value)
        assertNull(slice.points[3].app)
        assertTrue(slice.points[3].charging)
    }

    @Test fun aLongGapDoesNotBecomeScreenTimeOrZeroPower() {
        val slice = HistorySlice.read(listOf(row(1), row(21)), range, HistoryMetric.POWER)
        assertEquals(range.minutes, slice.missing)
        assertEquals(0, slice.screenMinutes)
        assertNull(slice.average)
        assertNull(slice.peak)
        assertNull(slice.first)
        assertNull(slice.last)
        assertTrue(slice.points.all { it.value == null })
    }

    @Test fun aMissingSensorIsDifferentFromAMissingMinute() {
        val readings = listOf(row(11, temp = 0.0, power = null))
        val slice = HistorySlice.read(readings, range, HistoryMetric.TEMPERATURE)
        assertNull(slice.hottest)
        assertNull(slice.average)
        assertEquals(range.minutes - 1, slice.missing)
        assertNull(HistorySlice.read(readings, range, HistoryMetric.POWER).peak)
        assertNull(HistorySlice.read(readings, range, HistoryMetric.CLOCK).peak)
        assertEquals(30.0, HistorySlice.read(readings, range, HistoryMetric.NETWORK).peak!!, 0.0)
    }

    @Test fun rawPeakAndAverageSurviveDownsamplingAndSparseBuckets() {
        val all = HistorySpan(0, 43_199 * minute)
        val rows = listOf(
            row(0, power = 2500.0, charging = true), row(1, power = -1000.0),
            row(43_199, power = -100.0),
        )
        val slice = HistorySlice.read(rows, all, HistoryMetric.POWER)
        assertEquals(160, slice.points.size)
        assertEquals(1750.0, slice.points.first().value!!, 0.0)
        assertEquals(100.0, slice.points.last().value!!, 0.0)
        assertEquals(1200.0, slice.average!!, 0.0)
        assertEquals(2500.0, slice.peak!!, 0.0)
        assertEquals(43_197, slice.missing)
    }
}
