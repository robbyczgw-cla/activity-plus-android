package xyz.activityplus.android.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** Calendar boundaries are local midnights, including across daylight saving changes. */
object DataPlan {
    data class Cycle(val start: ZonedDateTime, val end: ZonedDateTime)
    fun cycle(now: ZonedDateTime, day: Int): Cycle {
        val zone = now.zone
        val requested = day.coerceIn(1, 31)
        fun boundary(month: YearMonth) = month.atDay(minOf(requested, month.lengthOfMonth())).atStartOfDay(zone)
        val month = YearMonth.from(now)
        val startMonth = if (now.isBefore(boundary(month))) month.minusMonths(1) else month
        return Cycle(boundary(startMonth), boundary(startMonth.plusMonths(1)))
    }

    /** Uses complete local days only. A forecast needs at least two days of history. */
    fun forecast(cycle: Cycle, now: ZonedDateTime, completedBytes: Long, usedBytes: Long, limitBytes: Long): LocalDate? {
        val today = now.toLocalDate()
        val days = ChronoUnit.DAYS.between(cycle.start.toLocalDate(), today)
        if (days < 2 || completedBytes <= 0 || limitBytes <= usedBytes) return null
        val remainingDays = ceil((limitBytes - usedBytes).toDouble() / (completedBytes.toDouble() / days)).toLong()
        val reached = today.plusDays(remainingDays)
        return reached.takeIf { it.isBefore(cycle.end.toLocalDate()) }
    }

    fun hasForecast(cycle: Cycle, now: ZonedDateTime) = ChronoUnit.DAYS.between(cycle.start.toLocalDate(), now.toLocalDate()) >= 2
    fun now(zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime = ZonedDateTime.now(zone)
}
