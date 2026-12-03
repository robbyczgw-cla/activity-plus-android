package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.core.HistoryEvents.Action
import xyz.activityplus.android.core.HistoryEvents.Crash
import xyz.activityplus.android.core.HistoryEvents.Heat
import xyz.activityplus.android.core.HistoryEvents.Kind
import xyz.activityplus.android.core.HistoryEvents.Update

class HistoryEventsTest {
    private val min = 60_000L
    private val hour = 60 * min
    private val from = 1_700_000_000_000L / min * min
    private val to = from + 24 * hour

    private fun at(minutes: Long) = from + minutes * min
    private fun update(minutes: Long, pkg: String = "app") = UpdateDetect.Event(pkg, "1.0", 1, "2.0", 2, at(minutes))
    private fun mark(minutes: Long): HistoryEvents.Event = Update(at(minutes), "app", "2.0")
    private fun exit(minutes: Long, reason: Int, pkg: String = "app", importance: Int = 100) =
        ExitLog.Exit(pkg, at(minutes), 1, reason, importance, "")

    @Test fun collectsAllStoresIntoOneTimeLineOldestFirst() {
        val events = HistoryEvents.collect(
            from, to,
            updates = listOf(update(600, "maps")),
            thermal = listOf(Thermal.Event(at(100), ThermalStatus.NONE), Thermal.Event(at(120), ThermalStatus.SEVERE, "game"), Thermal.Event(at(150), ThermalStatus.NONE)),
            exits = listOf(exit(300, 6, "chat")),
            actions = listOf(Action(at(900), null, "NIGHT")),
        )
        assertEquals(listOf(Kind.HEAT, Kind.CRASH, Kind.UPDATE, Kind.ACTION), events.map { it.kind })
        val heat = events[0] as Heat
        assertEquals(at(120), heat.time)
        assertEquals("game", heat.pkg)
        assertEquals(30 * min, heat.durationMillis)
        assertEquals("2.0", (events[2] as Update).versionName)
    }

    @Test fun onlyCrashesAndFreezesOfAppsAreEvents() {
        // 4 crash, 5 native crash, 6 freeze (ANR); 3 is Android reclaiming memory, 10 the user stopping the app.
        val events = HistoryEvents.collect(from, to, emptyList(), emptyList(),
            listOf(exit(10, 4), exit(20, 5), exit(30, 6), exit(40, 3, importance = 400), exit(50, 10)), emptyList())
        assertEquals(listOf(4, 5, 6), events.map { (it as Crash).reason })
    }

    @Test fun eventsOutsideTheRangeAreLeftOut() {
        val events = HistoryEvents.collect(from, to, listOf(update(-5), update(5), update(24 * 60 + 5)), emptyList(), emptyList(), emptyList())
        assertEquals(listOf(at(5)), events.map { it.time })
    }

    @Test fun aHeatStretchStillOnRunsUntilTheEndOfTheRange() {
        val events = HistoryEvents.collect(from, to, emptyList(), listOf(Thermal.Event(at(24 * 60 - 10), ThermalStatus.MODERATE)), emptyList(), emptyList())
        val heat = events.single() as Heat
        assertTrue(heat.ongoing)
        assertEquals(10 * min, heat.durationMillis)
    }

    @Test fun nothingStoredIsNoEvents() {
        assertTrue(HistoryEvents.collect(from, to, emptyList(), emptyList(), emptyList(), emptyList()).isEmpty())
        assertTrue(HistoryEvents.markers(emptyList(), from, to, 160, 4).isEmpty())
    }

    @Test fun bucketsMatchTheChart() {
        assertEquals(160, HistoryEvents.bucketCount(from, to))
        assertEquals(2, HistoryEvents.bucketCount(from, from + min))
        assertEquals(0, HistoryEvents.bucketOf(from, from, to, 160))
        assertEquals(159, HistoryEvents.bucketOf(to, from, to, 160))
        // 24 h in 160 points: 9 minutes each.
        assertEquals(1, HistoryEvents.bucketOf(at(9), from, to, 160))
        assertEquals(0, HistoryEvents.bucketOf(at(8), from, to, 160))
    }

    @Test fun eventsInTheSamePointAreOneMarkerWithACount() {
        val events = listOf(mark(0), mark(3), mark(8))
        val markers = HistoryEvents.markers(events, from, to, 160, 1)
        assertEquals(1, markers.size)
        assertEquals(3, markers[0].events.size)
        assertEquals(0..0, markers[0].first..markers[0].last)
    }

    @Test fun markersCloserThanTheirWidthJoinAndNeverOverlap() {
        // Points 0, 2, 3 and 10, 11 with markers four points wide.
        val events = listOf(mark(0), mark(18), mark(27), mark(90), mark(99))
        val markers = HistoryEvents.markers(events, from, to, 160, 4)
        assertEquals(listOf(3, 2), markers.map { it.events.size })
        assertEquals(0, markers[0].first)
        assertEquals(3, markers[0].last)
        assertEquals(10, markers[1].first)
        markers.zipWithNext().forEach { (a, b) -> assertTrue(b.first > a.last) }
    }

    @Test fun aMarkerTakesTheShapeOfItsMostImportantKind() {
        val events = listOf(mark(0), Crash(at(1), "app", 4), Action(at(2), null, "NIGHT"))
        assertEquals(Kind.CRASH, HistoryEvents.markers(events, from, to, 160, 4).single().kind)
    }

    @Test fun aMarkerAtTheRightEdgeEndsWithTheChart() {
        val m = HistoryEvents.markers(listOf(mark(24 * 60)), from, to, 160, 4).single()
        assertEquals(159, m.first)
        assertEquals(159, m.last)
    }

    @Test fun eventsBeforeTheChartStartHaveNoMarker() {
        // A young history: the chart starts at hour 12, the range at hour 0.
        val chartFrom = from + 12 * hour
        val markers = HistoryEvents.markers(listOf(mark(60), mark(13 * 60)), chartFrom, to, 160, 1)
        assertEquals(listOf(at(13 * 60)), markers.flatMap { it.events }.map { it.time })
    }

    @Test fun findsTheMarkerOfAPointAndStepsBetweenMarkers() {
        val markers = HistoryEvents.markers(listOf(mark(0), mark(90), mark(900)), from, to, 160, 4)
        assertEquals(markers[1], HistoryEvents.at(markers, 12))
        assertNull(HistoryEvents.at(markers, 50))
        assertNull(HistoryEvents.at(markers, null))
        assertEquals(0, HistoryEvents.next(markers, null))
        assertEquals(10, HistoryEvents.next(markers, 0))
        assertEquals(100, HistoryEvents.next(markers, 11))
        assertNull(HistoryEvents.next(markers, 100))
        assertEquals(100, HistoryEvents.previous(markers, null))
        assertEquals(10, HistoryEvents.previous(markers, 100))
        assertEquals(0, HistoryEvents.previous(markers, 11))
        assertNull(HistoryEvents.previous(markers, 2))
    }
}
