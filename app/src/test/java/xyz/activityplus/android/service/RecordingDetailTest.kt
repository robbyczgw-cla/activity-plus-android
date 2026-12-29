package xyz.activityplus.android.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.core.SampleDetail
import xyz.activityplus.android.data.Monitor
import xyz.activityplus.android.data.Settings
import xyz.activityplus.android.data.StatusItem
import xyz.activityplus.android.ui.Fixtures

class RecordingDetailTest {
    @Test fun serviceNeedsClocksForWidgetsOrWhenSelectedInEitherLayout() {
        assertEquals(SampleDetail.LIVE, recordingDetail(Settings(), false))
        assertEquals(SampleDetail.CLOCKS, recordingDetail(Settings(), true))
        assertEquals(SampleDetail.CLOCKS, recordingDetail(Settings(iconItem = StatusItem.CLOCK), false))
        assertEquals(SampleDetail.CLOCKS, recordingDetail(Settings(items = Settings().items + StatusItem.CLOCK), false))
    }

    @Test fun onlyReuseDetailsWithinTheSameMinuteAndWithoutAVisibleScreen() {
        assertTrue(SampleDetail.LIVE.canReuse(60_000, 119_999))
        assertTrue(SampleDetail.CLOCKS.canReuse(60_000, 62_000))
        assertFalse(SampleDetail.FULL.canReuse(60_000, 62_000))
        assertFalse(SampleDetail.LIVE.canReuse(119_999, 120_000))
        assertFalse(SampleDetail.LIVE.canReuse(119_999, 83_000))
        assertFalse(SampleDetail.CLOCKS.canReuse(60_000, 3_600_000))
    }

    @Test fun sparklineKeepsOnlyTheNewestPointsWithoutChangingPublishedLists() {
        val s = Fixtures.snapshot()
        val limit = Monitor.Series.CAPACITY
        var live = Monitor.Series()
        for (i in 1..limit) live = live.adding(s.copy(network = s.network.copy(rxBytesPerSecond = i.toDouble())))
        val next = live.adding(s)
        assertEquals((1..limit).map { it.toDouble() }, live.rx)
        assertEquals((2..limit).map { it.toDouble() } + 0.0, next.rx)
        assertEquals(List<Double?>(limit) { null }, next.power)
        assertEquals(List(limit) { 0.5 }, next.memory)
    }
}
