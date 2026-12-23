package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.core.OsUpdate.BuildInfo
import xyz.activityplus.android.core.OsUpdate.DayMetrics
import xyz.activityplus.android.core.OsUpdate.Delta
import xyz.activityplus.android.core.OsUpdate.Event
import xyz.activityplus.android.core.OsUpdate.Kind
import xyz.activityplus.android.core.OsUpdate.Metric
import xyz.activityplus.android.core.OsUpdate.Verdict
import java.time.LocalDate
import java.time.ZoneId

class OsUpdateTest {
    private val zone: ZoneId = ZoneId.of("UTC")
    private val updateDay: LocalDate = LocalDate.of(2026, 10, 10)
    private val updateMillis: Long = updateDay.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private val baseBuild = BuildInfo(
        fingerprint = "google/husky/husky:15/AP2A.241005.015/123456:user/release-keys",
        release = "15",
        securityPatch = "2026-09-05",
        buildId = "AP2A.241005.015",
        playSystemCode = 350912000L,
    )

    private val patchEvent = Event(
        timeMillis = updateMillis,
        kind = Kind.SECURITY_PATCH,
        oldValue = "2026-09-05",
        newValue = "2026-10-05",
        fingerprint = "google/husky/husky:15/AP2A.241005.016/123457:user/release-keys",
        release = "15",
        securityPatch = "2026-10-05",
        buildId = "AP2A.241005.016",
    )

    private fun makeDays(
        before: List<DayMetrics>,
        after: List<DayMetrics>,
        extra: Map<String, DayMetrics> = emptyMap(),
    ): Map<String, DayMetrics> {
        val out = LinkedHashMap<String, DayMetrics>()
        val beforeDates = (before.size downTo 1).map { updateDay.minusDays(it.toLong()).toString() }
        beforeDates.zip(before).forEach { (d, m) -> out[d] = m.copy(day = d) }
        after.forEachIndexed { idx, m ->
            val d = updateDay.plusDays((idx + OsUpdate.SETTLE_DAYS).toLong()).toString()
            out[d] = m.copy(day = d)
        }
        out.putAll(extra)
        return out
    }

    // ---- detect

    @Test fun firstObservationReturnsNull() {
        assertNull(OsUpdate.detect(null, baseBuild, updateMillis))
    }

    @Test fun unchangedBuildReturnsNull() {
        assertNull(OsUpdate.detect(baseBuild, baseBuild.copy(), updateMillis))
    }

    @Test fun androidVersionUpgradeHasHighestPriority() {
        val next = baseBuild.copy(
            fingerprint = "google/husky/husky:16/BP1A.251005.001/999999:user/release-keys",
            release = "16",
            securityPatch = "2026-10-05",
            buildId = "BP1A.251005.001",
            playSystemCode = 360100000L,
        )
        val e = OsUpdate.detect(baseBuild, next, updateMillis)
        assertNotNull(e)
        assertEquals(Kind.ANDROID_VERSION, e!!.kind)
        assertEquals("15", e.oldValue)
        assertEquals("16", e.newValue)
        assertEquals(updateMillis, e.timeMillis)
    }

    @Test fun securityPatchBeatsSystemBuildAndPlaySystem() {
        val next = baseBuild.copy(
            fingerprint = "google/husky/husky:15/AP2A.241005.016/123457:user/release-keys",
            securityPatch = "2026-10-05",
            buildId = "AP2A.241005.016",
            playSystemCode = 351012000L,
        )
        val e = OsUpdate.detect(baseBuild, next, updateMillis)!!
        assertEquals(Kind.SECURITY_PATCH, e.kind)
        assertEquals("2026-09-05", e.oldValue)
        assertEquals("2026-10-05", e.newValue)
    }

    @Test fun systemBuildBeatsPlaySystem() {
        val next = baseBuild.copy(
            fingerprint = "google/husky/husky:15/AP2A.241005.015.B1/123458:user/release-keys",
            buildId = "AP2A.241005.015.B1",
            playSystemCode = 351012000L,
        )
        val e = OsUpdate.detect(baseBuild, next, updateMillis)!!
        assertEquals(Kind.SYSTEM_BUILD, e.kind)
        assertEquals("AP2A.241005.015", e.oldValue)
        assertEquals("AP2A.241005.015.B1", e.newValue)
    }

    @Test fun fingerprintOnlyChangeDetectedAsSystemBuild() {
        val next = baseBuild.copy(
            fingerprint = "google/husky/husky:15/AP2A.241005.015/123999:user/release-keys",
        )
        val e = OsUpdate.detect(baseBuild, next, updateMillis)!!
        assertEquals(Kind.SYSTEM_BUILD, e.kind)
        assertEquals(baseBuild.fingerprint, e.oldValue)
        assertEquals(next.fingerprint, e.newValue)
    }

    @Test fun playSystemUpdateDetectedWhenOnlyPlayCodeChanges() {
        val next = baseBuild.copy(playSystemCode = 351012000L)
        val e = OsUpdate.detect(baseBuild, next, updateMillis)!!
        assertEquals(Kind.PLAY_SYSTEM, e.kind)
        assertEquals("350912000", e.oldValue)
        assertEquals("351012000", e.newValue)
    }

    @Test fun playSystemBecomingKnownDoesNotFalseTrigger() {
        val prev = baseBuild.copy(playSystemCode = null)
        assertNull(OsUpdate.detect(prev, baseBuild, updateMillis))
    }

    // ---- settling & window guards

    @Test fun daysZeroToTwoAreSettling() {
        for (d in 0..2) {
            val v = OsUpdate.compare(patchEvent, emptyMap(), updateDay.plusDays(d.toLong()), zone)
            assertEquals(Verdict.Settling(patchEvent, d), v)
        }
    }

    @Test fun fewerThanThreeBeforeDaysIsTooLittleBefore() {
        val days = makeDays(
            before = List(2) { DayMetrics("", screenOnMw = 1500.0) },
            after = List(5) { DayMetrics("", screenOnMw = 2200.0) },
        )
        val v = OsUpdate.compare(patchEvent, days, updateDay.plusDays(8), zone)
        assertEquals(Verdict.TooLittleBefore(patchEvent, 2), v)
    }

    @Test fun updateDayAndTodayAreExcludedFromMedians() {
        val normal = DayMetrics("", screenOnMw = 1500.0, screenOffPercentPerHour = 0.6, nightDeepShare = 0.90, nightDrainPerHour = 0.5, throttledMinutes = 1.0)
        val extreme = DayMetrics("", screenOnMw = 9000.0, screenOffPercentPerHour = 8.0, nightDeepShare = 0.10, nightDrainPerHour = 6.0, throttledMinutes = 120.0)
        val today = updateDay.plusDays(6) // after window: Oct 13..15 (3 days)
        val days = makeDays(
            before = List(5) { normal },
            after = List(3) { normal },
            extra = mapOf(
                updateDay.toString() to extreme.copy(day = updateDay.toString()),
                today.toString() to extreme.copy(day = today.toString()),
            ),
        )
        val v = OsUpdate.compare(patchEvent, days, today, zone) as Verdict.Compared
        assertEquals(5, v.beforeDays)
        assertEquals(3, v.afterDays)
        assertTrue(v.deltas.isEmpty())
    }

    @Test fun windowsAreCappedAtSevenDaysBeforeAndFourteenDaysAfter() {
        val normal = DayMetrics("", screenOnMw = 1500.0)
        val outOfWindow = DayMetrics("", screenOnMw = 5000.0)
        val days = LinkedHashMap<String, DayMetrics>()
        for (i in 1..10) {
            val d = updateDay.minusDays(i.toLong()).toString()
            days[d] = (if (i <= 7) normal else outOfWindow).copy(day = d)
        }
        for (i in 1..20) {
            val d = updateDay.plusDays(i.toLong()).toString()
            days[d] = (if (i <= 14) normal else outOfWindow).copy(day = d)
        }
        val v = OsUpdate.compare(patchEvent, days, updateDay.plusDays(25), zone) as Verdict.Compared
        assertEquals(7, v.beforeDays)
        assertEquals("days 3 to 14", 12, v.afterDays)
        assertTrue(v.deltas.isEmpty())
    }

    @Test fun singleOutlierDayAfterDoesNotMoveMedian() {
        val normal = DayMetrics("", screenOnMw = 1500.0, screenOffPercentPerHour = 0.6)
        val spike = DayMetrics("", screenOnMw = 4500.0, screenOffPercentPerHour = 4.0)
        val days = makeDays(
            before = List(5) { normal },
            after = listOf(normal, normal, spike, normal, normal),
        )
        val v = OsUpdate.compare(patchEvent, days, updateDay.plusDays(8), zone) as Verdict.Compared
        assertTrue(v.deltas.isEmpty())
    }

    @Test fun settlingDaysAreNotHeldAgainstTheUpdate() {
        // Days 1 and 2 are terrible because Android re-indexes, days 3 and 4 are as before.
        val normal = DayMetrics("", screenOnMw = 1500.0)
        val busy = updateDay.plusDays(1).toString() to DayMetrics("", screenOnMw = 5000.0)
        val busy2 = updateDay.plusDays(2).toString() to DayMetrics("", screenOnMw = 5000.0)
        val days = makeDays(List(5) { normal }, List(2) { normal }, extra = mapOf(busy, busy2))
        // Day 3 and 4: the first settled days are not both over yet, so nothing is claimed.
        assertEquals(Verdict.TooLittleAfter(patchEvent), OsUpdate.compare(patchEvent, days, updateDay.plusDays(3), zone))
        assertEquals(Verdict.TooLittleAfter(patchEvent), OsUpdate.compare(patchEvent, days, updateDay.plusDays(4), zone))
        val v = OsUpdate.compare(patchEvent, days, updateDay.plusDays(5), zone) as Verdict.Compared
        assertTrue(v.deltas.isEmpty())
        assertEquals(listOf(Metric.SCREEN_POWER), v.steady)
    }

    @Test fun daysWithoutACommonMetricAreNotCalledUnchanged() {
        val days = makeDays(List(5) { DayMetrics("", screenOnMw = 1500.0) }, List(4) { DayMetrics("", nightDeepShare = 0.9) })
        assertEquals(Verdict.TooLittleAfter(patchEvent), OsUpdate.compare(patchEvent, days, updateDay.plusDays(7), zone))
    }

    @Test fun missingThrottlingLogIsNoCoolDay() {
        val days = makeDays(List(5) { DayMetrics("", screenOnMw = 1500.0) }, List(4) { DayMetrics("", screenOnMw = 1500.0) })
        val v = OsUpdate.compare(patchEvent, days, updateDay.plusDays(7), zone) as Verdict.Compared
        assertFalse(Metric.HEAT_THROTTLE in v.steady)
    }

    @Test fun aPlaySystemUpdateNeverHidesAnAndroidUpdate() {
        val play = patchEvent.copy(kind = Kind.PLAY_SYSTEM, timeMillis = updateMillis + 5 * 86_400_000L)
        assertEquals(patchEvent, OsUpdate.pick(listOf(patchEvent, play)))
        assertEquals(play, OsUpdate.pick(listOf(play)))
        val newer = patchEvent.copy(timeMillis = updateMillis + 86_400_000L)
        assertEquals(newer, OsUpdate.pick(listOf(newer, patchEvent)))
        assertNull(OsUpdate.pick(emptyList()))
    }

    // ---- per-metric thresholds

    @Test fun screenPowerRequiresBothTwentyPercentAnd250Mw() {
        val today = updateDay.plusDays(7)
        // +200 mW on 800 mW = +25% but < 250 mW -> no delta
        val smallAbs = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", screenOnMw = 800.0) }, List(4) { DayMetrics("", screenOnMw = 1000.0) }),
            today, zone,
        ) as Verdict.Compared
        assertTrue(smallAbs.deltas.isEmpty())

        // +300 mW on 3000 mW = +10% < 20% -> no delta
        val smallRel = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", screenOnMw = 3000.0) }, List(4) { DayMetrics("", screenOnMw = 3300.0) }),
            today, zone,
        ) as Verdict.Compared
        assertTrue(smallRel.deltas.isEmpty())

        // 1500 -> 1850 mW (+23.3%, +350 mW) -> regression
        val worse = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", screenOnMw = 1500.0) }, List(4) { DayMetrics("", screenOnMw = 1850.0) }),
            today, zone,
        ) as Verdict.Compared
        assertEquals(listOf(Delta(Metric.SCREEN_POWER, 1500.0, 1850.0, worse = true)), worse.deltas)

        // 1800 -> 1400 mW (-22.2%, -400 mW) -> improvement
        val better = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", screenOnMw = 1800.0) }, List(4) { DayMetrics("", screenOnMw = 1400.0) }),
            today, zone,
        ) as Verdict.Compared
        assertEquals(listOf(Delta(Metric.SCREEN_POWER, 1800.0, 1400.0, worse = false)), better.deltas)
    }

    @Test fun screenOffAndNightDrainRequireThirtyPercentAndPointFourPercentPerHour() {
        val today = updateDay.plusDays(7)
        // 0.5 -> 0.8 (+60%, +0.3 < 0.4) -> no delta
        val tooSmallAbs = OsUpdate.compare(
            patchEvent,
            makeDays(
                List(5) { DayMetrics("", screenOffPercentPerHour = 0.5, nightDrainPerHour = 0.5) },
                List(4) { DayMetrics("", screenOffPercentPerHour = 0.8, nightDrainPerHour = 0.8) },
            ),
            today, zone,
        ) as Verdict.Compared
        assertTrue(tooSmallAbs.deltas.isEmpty())

        // 2.0 -> 2.5 (+25% < 30%, +0.5) -> no delta
        val tooSmallRel = OsUpdate.compare(
            patchEvent,
            makeDays(
                List(5) { DayMetrics("", screenOffPercentPerHour = 2.0, nightDrainPerHour = 2.0) },
                List(4) { DayMetrics("", screenOffPercentPerHour = 2.5, nightDrainPerHour = 2.5) },
            ),
            today, zone,
        ) as Verdict.Compared
        assertTrue(tooSmallRel.deltas.isEmpty())

        // 0.6 -> 1.1 (+83%, +0.5) -> regression on both
        val worse = OsUpdate.compare(
            patchEvent,
            makeDays(
                List(5) { DayMetrics("", screenOffPercentPerHour = 0.6, nightDrainPerHour = 0.6) },
                List(4) { DayMetrics("", screenOffPercentPerHour = 1.1, nightDrainPerHour = 1.1) },
            ),
            today, zone,
        ) as Verdict.Compared
        assertEquals(2, worse.deltas.size)
        assertTrue(worse.deltas.all { it.worse })
        assertEquals(setOf(Metric.SCREEN_OFF_DRAIN, Metric.NIGHT_DRAIN), worse.deltas.map { it.metric }.toSet())
    }

    @Test fun nightDeepSleepRequiresTenPercentagePointsAndDropIsWorse() {
        val today = updateDay.plusDays(7)
        // 0.90 -> 0.82 (-0.08 < 0.10) -> no delta
        val minor = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", nightDeepShare = 0.90) }, List(4) { DayMetrics("", nightDeepShare = 0.82) }),
            today, zone,
        ) as Verdict.Compared
        assertTrue(minor.deltas.isEmpty())

        // 0.90 -> 0.80 (-0.10) -> worse = true
        val dropped = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", nightDeepShare = 0.90) }, List(4) { DayMetrics("", nightDeepShare = 0.80) }),
            today, zone,
        ) as Verdict.Compared
        assertEquals(1, dropped.deltas.size)
        assertEquals(Metric.NIGHT_DEEP_SLEEP, dropped.deltas[0].metric)
        assertTrue(dropped.deltas[0].worse)

        // 0.72 -> 0.88 (+0.16) -> worse = false
        val improved = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", nightDeepShare = 0.72) }, List(4) { DayMetrics("", nightDeepShare = 0.88) }),
            today, zone,
        ) as Verdict.Compared
        assertEquals(1, improved.deltas.size)
        assertFalse(improved.deltas[0].worse)
    }

    @Test fun heatThrottleRequiresFiftyPercentAndFiveMinutesPerDay() {
        val today = updateDay.plusDays(7)
        // 0 -> 3 min -> no delta (< 5 min)
        val tiny = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", throttledMinutes = 0.0) }, List(4) { DayMetrics("", throttledMinutes = 3.0) }),
            today, zone,
        ) as Verdict.Compared
        assertTrue(tiny.deltas.isEmpty())

        // 20 -> 26 min (+30% < 50%) -> no delta
        val smallRel = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", throttledMinutes = 20.0) }, List(4) { DayMetrics("", throttledMinutes = 26.0) }),
            today, zone,
        ) as Verdict.Compared
        assertTrue(smallRel.deltas.isEmpty())

        // 0 -> 8 min -> regression
        val started = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", throttledMinutes = 0.0) }, List(4) { DayMetrics("", throttledMinutes = 8.0) }),
            today, zone,
        ) as Verdict.Compared
        assertEquals(listOf(Delta(Metric.HEAT_THROTTLE, 0.0, 8.0, worse = true)), started.deltas)

        // 12 -> 4 min (-67%, -8 min) -> improvement
        val cooled = OsUpdate.compare(
            patchEvent,
            makeDays(List(5) { DayMetrics("", throttledMinutes = 12.0) }, List(4) { DayMetrics("", throttledMinutes = 4.0) }),
            today, zone,
        ) as Verdict.Compared
        assertEquals(listOf(Delta(Metric.HEAT_THROTTLE, 12.0, 4.0, worse = false)), cooled.deltas)
    }

    @Test fun regressionsAreListedBeforeImprovements() {
        val today = updateDay.plusDays(7)
        val before = List(5) {
            DayMetrics("", screenOnMw = 2200.0, nightDeepShare = 0.92, throttledMinutes = 0.0)
        }
        val after = List(4) {
            DayMetrics("", screenOnMw = 1500.0, nightDeepShare = 0.72, throttledMinutes = 10.0)
        }
        val v = OsUpdate.compare(patchEvent, makeDays(before, after), today, zone) as Verdict.Compared
        assertEquals(listOf(Metric.NIGHT_DEEP_SLEEP, Metric.HEAT_THROTTLE, Metric.SCREEN_POWER), v.deltas.map { it.metric })
        assertTrue(v.deltas[0].worse)
        assertTrue(v.deltas[1].worse)
        assertFalse(v.deltas[2].worse)
    }
}
