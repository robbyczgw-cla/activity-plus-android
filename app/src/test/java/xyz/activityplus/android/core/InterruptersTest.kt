package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.core.Interrupters.ACTIVITY_RESUMED
import xyz.activityplus.android.core.Interrupters.Count
import xyz.activityplus.android.core.Interrupters.NOTIFICATION_INTERRUPTION
import xyz.activityplus.android.core.Interrupters.SCREEN_INTERACTIVE
import xyz.activityplus.android.core.Interrupters.SCREEN_NON_INTERACTIVE
import xyz.activityplus.android.core.Interrupters.State

class InterruptersTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    /** Midnight of day 0; the synthetic days are plain multiples of 24 hours. */
    private val start = 1_800_000_000_000L - 1_800_000_000_000L % day
    private val dayOf = { t: Long -> "d" + (t - start).floorDiv(day) }

    private fun irq(pkg: String, t: Long) = Triple(NOTIFICATION_INTERRUPTION, pkg as String?, t)
    private fun on(t: Long) = Triple(SCREEN_INTERACTIVE, "android" as String?, t)
    private fun off(t: Long) = Triple(SCREEN_NON_INTERACTIVE, "android" as String?, t)
    private fun opened(pkg: String, t: Long) = Triple(ACTIVITY_RESUMED, pkg as String?, t)

    private fun tally(vararg e: Triple<Int, String?, Long>, from: Long = start) = Interrupters.tally(e.toList(), from, dayOf)

    @Test fun countsPerAppAndDay() {
        val t = tally(
            irq("chat", start + hour), irq("chat", start + 2 * hour), irq("mail", start + 3 * hour),
            irq("chat", start + day + hour),
        )
        assertEquals(listOf(Count("chat", 2, 0), Count("mail", 1, 0)), t.on("d0"))
        assertEquals(listOf(Count("chat", 1, 0)), t.on("d1"))
        assertEquals(listOf(Count("chat", 3, 0), Count("mail", 1, 0)), t.total())
        assertEquals(4, t.events)
        assertTrue(t.on("d5").isEmpty())
    }

    @Test fun otherEventTypesAndEventsWithoutAPackageDoNotCount() {
        val t = tally(Triple(7, "chat", start + hour), Triple(NOTIFICATION_INTERRUPTION, null, start + hour), irq("chat", start + 2 * hour))
        assertEquals(listOf(Count("chat", 1, 0)), t.total())
    }

    @Test fun lookbackOnlyTellsTheScreenState() {
        // The pass for "today" starts a day early; yesterday's interruption is not today's.
        val t = tally(irq("chat", start - hour), off(start - hour / 2), irq("mail", start + hour), on(start + hour + 2_000))
        assertEquals(listOf(Count("mail", 1, 1)), t.total())
        assertEquals(1, t.events)
    }

    @Test fun screenComingOnRightAfterADarkScreenInterruptionIsCredited() {
        val t = tally(off(start), irq("chat", start + hour), on(start + hour + 3_000))
        assertEquals(listOf(Count("chat", 1, 1)), t.total())
    }

    @Test fun screenComingOnLaterIsNotCredited() {
        val t = tally(off(start), irq("chat", start + hour), on(start + hour + Interrupters.SCREEN_ON_WINDOW_MS + 1))
        assertEquals(listOf(Count("chat", 1, 0)), t.total())
    }

    @Test fun interruptionWhileTheScreenIsOnIsNotCredited() {
        // The screen was on: a second "on" (some phones send it twice) is no screen turned on.
        val t = tally(on(start), irq("chat", start + hour), on(start + hour + 1_000))
        assertEquals(listOf(Count("chat", 1, 0)), t.total())
    }

    @Test fun screenOnWithoutAnyEarlierScreenEventMeansItWasOff() {
        val t = tally(irq("chat", start + hour), on(start + hour + 500))
        assertEquals(listOf(Count("chat", 1, 1)), t.total())
    }

    @Test fun onlyTheLatestInterruptionGetsTheScreenOn() {
        val t = tally(off(start), irq("chat", start + hour), irq("mail", start + hour + 1_000), on(start + hour + 2_000))
        assertEquals(listOf(Count("mail", 1, 1), Count("chat", 1, 0)), t.total())
    }

    @Test fun screenOffInBetweenClearsTheCandidate() {
        val t = tally(off(start), irq("chat", start + hour), off(start + hour + 500), on(start + hour + 1_000))
        assertEquals(listOf(Count("chat", 1, 0)), t.total())
    }

    @Test fun oneScreenOnIsCreditedOnce() {
        val t = tally(off(start), irq("chat", start + hour), on(start + hour + 1_000), off(start + hour + 5_000), on(start + hour + 6_000))
        assertEquals(listOf(Count("chat", 1, 1)), t.total())
    }

    @Test fun screenOnIsCountedOnTheDayOfTheInterruption() {
        val t = tally(off(start), irq("chat", start + day - 1_000), on(start + day + 1_000))
        assertEquals(listOf(Count("chat", 1, 1)), t.on("d0"))
        assertTrue(t.on("d1").isEmpty())
    }

    @Test fun usedDaysAreDaysWithTheScreenOnOrAnAppOpened() {
        val t = tally(on(start + hour), opened("maps", start + day + hour), opened("maps", start + day + 2 * hour), off(start + 2 * day + hour))
        assertEquals(2, t.usedDays)
        assertEquals(0, t.events)
    }

    @Test fun mostInterruptionsFirstThenScreenOnsThenName() {
        val t = tally(
            irq("b", start + 1), irq("a", start + 2), off(start + 3), irq("c", start + hour), on(start + hour + 1),
        )
        assertEquals(listOf("c", "a", "b"), t.total().map { it.pkg })
    }

    @Test fun statesSayWhatTheyCanKnow() {
        val chat = Count("chat", 3, 0)
        val reporting = tally(irq("chat", start + hour))
        val silentWeek = tally(on(start), on(start + day), on(start + 2 * day))
        val twoQuietDays = tally(on(start), on(start + day))
        assertEquals(State.SOME, Interrupters.state(listOf(chat), reporting))
        // Nothing today, but the phone did report some this week: a quiet day.
        assertEquals(State.NONE, Interrupters.state(emptyList(), reporting))
        // Three days of use without a single one: the phone may not report them.
        assertEquals(State.NOT_REPORTED, Interrupters.state(emptyList(), silentWeek))
        assertEquals(State.TOO_EARLY, Interrupters.state(emptyList(), twoQuietDays))
        assertEquals(State.TOO_EARLY, Interrupters.state(emptyList(), Interrupters.Tally.EMPTY))
    }

    @Test fun noisyStartsAtTheThreshold() {
        val day = listOf(
            Count("chat", Interrupters.NOISY_PER_DAY + 10, 2),
            Count("mail", Interrupters.NOISY_PER_DAY, 0),
            Count("news", Interrupters.NOISY_PER_DAY - 1, 9),
        )
        assertEquals(listOf("chat", "mail"), Interrupters.noisy(day).map { it.pkg })
    }

    @Test fun ownPackageIsExcludedFromCountsButStillProvesReporting() {
        val c = Interrupters.Counter(start, dayOf, excludePackage = "xyz.activityplus.android")
        c.add(SCREEN_NON_INTERACTIVE, "android", start)
        c.add(NOTIFICATION_INTERRUPTION, "xyz.activityplus.android", start + hour)
        c.add(SCREEN_INTERACTIVE, "android", start + hour + 1_000)
        c.add(NOTIFICATION_INTERRUPTION, "chat", start + 2 * hour)
        val t = c.result()
        assertEquals(2, t.events)
        assertEquals(listOf(Count("chat", 1, 0)), t.total())
    }

    @Test fun diagnosisNamesTwoNoisyAppsAtMostAndOpensTheirNotificationSettings() {
        val noisy = listOf(Count("xyz.activityplus.android", 99, 0), Count("chat", 80, 5), Count("mail", 60, 0), Count("news", 55, 0)).map { it to it.pkg.uppercase() }
        val f = Diagnosis.run(
            Diagnosis.Input(
                60_000_000_000L, 128_000_000_000L, 3_000_000_000L, 250_000_000L, false, ThermalStatus.NONE, 30.0, false, 3600,
                0.95, BatteryHealth.GOOD, 1f, null, emptyList(), emptyMap(), 4000.0, 3.9, start,
                ownPackage = "xyz.activityplus.android", noisyApps = noisy,
            )
        ).filter { it.kind == Diagnosis.Kind.NOISY_NOTIFICATIONS }
        assertEquals(listOf("CHAT", "MAIL"), f.map { it.app })
        assertTrue(f.all { it.fix == Diagnosis.Fix.NOTIFICATION_SETTINGS && it.severity == Diagnosis.Severity.INFO })
        assertEquals(5.0, f.first().values["screenOn"])
    }
}
