package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class BatteryPlanTest {
    private val zone = ZoneId.of("Europe/Vienna")
    private val utc = ZoneOffset.UTC
    private fun ts(instant: String) = Instant.parse(instant).toEpochMilli()
    private val friday = ts("2026-10-09T22:30:00Z")
    private val midnight = LocalTime.MIDNIGHT

    @Test fun noRateStillHasBudget() {
        for (rate in listOf(null, 0.0, -0.1, 7.0, Double.NaN, Double.NEGATIVE_INFINITY)) {
            val p = Forecast.plan(null, friday, midnight, 0.45, 0.15, rate, utc)
            assertFalse(p.byPattern)
            assertNull(p.remaining)
            assertEquals(20.0, p.budget, 1e-8)
        }
    }

    @Test fun currentRateCrossesMidnightAndSwitchingReserveOnlyChangesTheBudget() {
        val morning = LocalTime.of(2, 30)
        val p = Forecast.plan(Forecast.profile(emptyList(), emptyList()), friday, morning, .60, .20, -8.0, utc)
        assertFalse(p.byPattern)
        assertEquals(ts("2026-10-10T02:30:00Z"), p.target)
        assertEquals(.28, p.remaining!!, 1e-8)
        assertEquals(10.0, p.budget, 1e-8)
        val other = Forecast.plan(null, friday, morning, .60, .30, -8.0, utc)
        assertEquals(7.5, other.budget, 1e-8)
        assertEquals(p.remaining!!, other.remaining!!, 1e-8)
    }

    @Test fun emptyAndExhaustedReserveNeverGoNegative() {
        val p = Forecast.plan(null, friday, midnight, .12, .15, -12.0, utc)
        assertEquals(0.0, p.budget, 0.0)
        assertEquals(0.0, p.remaining!!, 0.0)
    }

    @Test fun profileTakesPrecedenceAndSplitsAtMidnight() {
        val profile = Forecast.Profile(List(24) { 4.0 }, List(24) { 2.0 }, List(24) { 3.0 }, 3.0, 100000.0)
        val p = Forecast.plan(profile, friday, LocalTime.of(0, 30), .45, .15, -25.0, utc)
        assertTrue(p.byPattern)
        // 1.5 hours of Friday at 4 points per hour, half an hour of Saturday at 2.
        assertEquals(.38, p.remaining!!, 1e-8)
        assertEquals(p.target.toDouble(), Forecast.reach(profile, friday, .45, .38, utc)!!.toDouble(), 1.0)
    }

    @Test fun nonexistentLocalTimeMovesForwardAndBudgetUsesRealElapsedHours() {
        // 01:30 CET to 03:30 CEST, a single elapsed hour.
        val start = ts("2026-03-29T00:30:00Z")
        val p = Forecast.plan(null, start, LocalTime.of(2, 30), .50, .20, -10.0, zone)
        assertEquals(ts("2026-03-29T01:30:00Z"), p.target)
        assertEquals(30.0, p.budget, 1e-8)
        assertEquals(.40, p.remaining!!, 1e-8)
    }

    @Test fun repeatedLocalTimeUsesFirstFutureOccurrence() {
        val time = LocalTime.of(2, 30)
        val first = ts("2026-10-25T00:30:00Z")
        val second = ts("2026-10-25T01:30:00Z")
        assertEquals(first, Forecast.nextTarget(first - 1, time, zone))
        assertEquals(second, Forecast.nextTarget(first + 1, time, zone))
        assertEquals(ts("2026-10-26T01:30:00Z"), Forecast.nextTarget(second, time, zone))
    }

    @Test fun chargingIntervalsCanBeNestedAndInReverseOrder() {
        val samples = (0..5).map { Forecast.Sample(friday + it * 3600000, .9 - it * .02) }
        val slots = listOf(
            (friday + 4 * 3600000 + 1)..(friday + 4 * 3600000 + 2),
            (friday + 3600000 + 2)..(friday + 3600000 + 3),
            (friday + 3600000 + 1)..(friday + 2 * 3600000 + 1),
        )
        assertEquals(7200.0, Forecast.profile(samples, slots, utc).observedSeconds, .001)
    }

    @Test fun profileSkipsTheMissingHourAndCombinesBothOccurrencesInAutumn() {
        fun profile(start: String) = Forecast.profile(
            (0..3).map { Forecast.Sample(ts(start) + it * 3600000, listOf(.9, .88, .84, .78)[it]) },
            emptyList(), zone,
        )
        val spring = profile("2026-03-29T00:00:00Z")
        assertEquals(2.0, spring.weekend[1]!!, 1e-8)
        assertNull(spring.weekend[2])
        assertEquals(4.0, spring.weekend[3]!!, 1e-8)
        val autumn = profile("2026-10-25T00:00:00Z")
        assertEquals(3.0, autumn.weekend[2]!!, 1e-8)
        assertEquals(6.0, autumn.weekend[3]!!, 1e-8)
    }

    @Test fun halfHourDstJumpDoesNotShiftTheRestOfTheDay() {
        val lordHowe = ZoneId.of("Australia/Lord_Howe")
        val start = ts("2026-10-03T15:30:00Z") // 02:30, immediately after the clocks jump
        val rows = listOf(.9, .88, .84, .80).mapIndexed { i, level -> Forecast.Sample(start + i * 1800000, level) }
        val learned = Forecast.profile(rows, emptyList(), lordHowe)
        assertEquals(4.0, learned.weekend[2]!!, 1e-8)
        assertEquals(8.0, learned.weekend[3]!!, 1e-8)
        val rates = List(24) { if (it == 2) 4.0 else 8.0 }
        val p = Forecast.Profile(rates, rates, rates, 8.0, 100000.0)
        val plan = Forecast.plan(p, start, LocalTime.of(4, 0), .90, .15, null, lordHowe)
        assertEquals(.80, plan.remaining!!, 1e-8)
    }
}
