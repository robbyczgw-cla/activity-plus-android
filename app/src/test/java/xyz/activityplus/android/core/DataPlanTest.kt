package xyz.activityplus.android.core

import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DataPlanTest {
    private fun date(value: String) = ZonedDateTime.parse(value)

    @Test fun shortMonthsAndYearEnd() {
        val feb = DataPlan.cycle(date("2024-02-29T12:00:00+01:00[Europe/Vienna]"), 31)
        assertEquals(LocalDate.of(2024, 2, 29), feb.start.toLocalDate())
        assertEquals(LocalDate.of(2024, 3, 31), feb.end.toLocalDate())
        val year = DataPlan.cycle(date("2025-01-02T12:00:00+01:00[Europe/Vienna]"), 15)
        assertEquals(LocalDate.of(2024, 12, 15), year.start.toLocalDate())
        assertEquals(LocalDate.of(2025, 1, 15), year.end.toLocalDate())
    }

    @Test fun dstUsesLocalMidnight() {
        val c = DataPlan.cycle(date("2025-03-30T12:00:00+02:00[Europe/Vienna]"), 30)
        assertEquals(0, c.start.hour)
        assertEquals(0, c.end.hour)
        assertEquals(1, c.start.offset.totalSeconds / 3600)
        assertEquals(2, c.end.offset.totalSeconds / 3600)
    }

    @Test fun forecastUsesCompletedDaysAndRequiresHistory() {
        val now = date("2025-01-11T12:00:00+01:00[Europe/Vienna]")
        val c = DataPlan.cycle(now, 1)
        assertEquals(LocalDate.of(2025, 1, 21), DataPlan.forecast(c, now, 1000, 1000, 2000))
        assertNull(DataPlan.forecast(c, now, 1000, 1000, 5000))
        val early = date("2025-01-02T12:00:00+01:00[Europe/Vienna]")
        assertFalse(DataPlan.hasForecast(DataPlan.cycle(early, 1), early))
        assertNull(DataPlan.forecast(DataPlan.cycle(early, 1), early, 100, 100, 200))
    }
}
