package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.core.Diagnosis.Kind

class DiagnosisTest {
    private val gb = 1_000_000_000L
    private val now = 1_800_000_000_000L

    private fun app(
        pkg: String, label: String = pkg, screen: Long = 0, service: Long = 0, bg: Long = 0,
        storage: Long = 0, lastUsed: Long = now, installed: Long = 0, system: Boolean = false,
    ) = AppUsage(
        pkg, label, system, screen, 0, service, 0, 0, bg, storage, 0, 0, lastUsed, installed,
    )

    private fun input(
        free: Long = 60 * gb, total: Long = 128 * gb, avail: Long = 3 * gb, threshold: Long = gb / 4,
        thermal: ThermalStatus = ThermalStatus.NONE, temp: Double = 30.0, uptime: Long = 3600,
        health: Double? = 0.95, apps: List<AppUsage> = emptyList(),
        energy: Map<String, Pair<Double, Double>> = emptyMap(), animator: Float = 1f,
        wakeLimit: List<Pair<WakeLimit.Verdict, String>> = emptyList(),
        dozeAlarms: List<Pair<Schedule.Costly, String>> = emptyList(),
    ) = Diagnosis.Input(
        free, total, avail, threshold, false, thermal, temp, false, uptime, health, BatteryHealth.GOOD,
        animator, "Chrome", apps, energy, 4000.0, 3.9, now, wakeLimit = wakeLimit, dozeAlarms = dozeAlarms,
    )

    @Test fun healthyPhoneHasNoFindings() {
        assertTrue(Diagnosis.run(input()).isEmpty())
    }

    @Test fun fullStorageIsBadAndListsUnusedApps() {
        val old = now - 90L * 86_400_000
        val f = Diagnosis.run(
            input(free = 2 * gb / 3, apps = listOf(app("big.game", "Big Game", storage = 4 * gb, lastUsed = old, installed = old)))
        )
        assertEquals(Kind.STORAGE_FULL, f.first().kind)
        assertEquals(Diagnosis.Severity.BAD, f.first().severity)
        val unused = f.single { it.kind == Kind.UNUSED_APPS }
        assertEquals("Big Game", unused.app)
    }

    @Test fun heatNamesTheAppOnScreen() {
        val f = Diagnosis.run(input(thermal = ThermalStatus.SEVERE, temp = 44.0))
        val hot = f.single { it.kind == Kind.HOT }
        assertEquals(Diagnosis.Severity.BAD, hot.severity)
        assertEquals("Chrome", hot.app)
    }

    @Test fun topDrainAppNeedsAClearShare() {
        val energy = mapOf("com.game" to (900.0 to 3600.0), "com.chat" to (300.0 to 1800.0))
        val f = Diagnosis.run(input(apps = listOf(app("com.game", "Game")), energy = energy))
        assertEquals("Game", f.single { it.kind == Kind.TOP_DRAIN_APP }.app)

        val even = mapOf("a" to (310.0 to 1.0), "b" to (300.0 to 1.0), "c" to (300.0 to 1.0), "d" to (300.0 to 1.0))
        assertTrue(Diagnosis.run(input(energy = even)).none { it.kind == Kind.TOP_DRAIN_APP })
    }

    @Test fun activityPlusIsNeverTheCulprit() {
        val energy = mapOf("xyz.activityplus.android" to (900.0 to 600.0), "com.chat" to (100.0 to 600.0))
        val f = Diagnosis.run(input(energy = energy).copy(ownPackage = "xyz.activityplus.android"))
        assertTrue(f.none { it.kind == Kind.TOP_DRAIN_APP })
    }

    @Test fun backgroundServiceForHoursWithoutScreenTime() {
        val f = Diagnosis.run(input(apps = listOf(app("com.sync", "Sync", screen = 60, service = 5 * 3600))))
        assertEquals("Sync", f.single { it.kind == Kind.BACKGROUND_SERVICE }.app)
    }

    @Test fun vpnServiceIsNotABackgroundProblem() {
        val apps = listOf(
            app("com.tailscale", "Tailscale", screen = 0, service = 16 * 3600),
            app("com.sync", "Sync", screen = 60, service = 16 * 3600),
        )
        val f = Diagnosis.run(input(apps = apps).copy(vpnPackages = setOf("com.tailscale")))
        assertEquals(listOf("Sync"), f.filter { it.kind == Kind.BACKGROUND_SERVICE }.map { it.app })
    }

    @Test fun screenOffDrainInPercentPerHour() {
        // 4000 mAh * 3.9 V = 15.6 Wh; 1.56 Wh over 2 h = 5 %/h.
        val f = Diagnosis.run(input(energy = mapOf(DrainTracker.SCREEN_OFF to (1560.0 to 7200.0))))
        val off = f.single { it.kind == Kind.SCREEN_OFF_DRAIN }
        assertEquals(5.0, off.values["percentPerHour"]!!, 1e-9)
        assertEquals(Diagnosis.Severity.BAD, off.severity)
    }

    @Test fun smallThingsAreInfo() {
        val f = Diagnosis.run(input(uptime = 20 * 86_400L, animator = 1.5f, health = 0.7))
        assertEquals(setOf(Kind.LONG_UPTIME, Kind.SLOW_ANIMATIONS, Kind.BATTERY_WORN), f.map { it.kind }.toSet())
    }

    @Test fun wakelockLimitNamesTheAppAndOpensItsInfo() {
        val v = WakeLimit.Verdict("com.chat", exceededDays = 3, measuredDays = 20, worstMs = 5 * 3_600_000L)
        val f = Diagnosis.run(input(wakeLimit = listOf(v to "Chat"))).single { it.kind == Kind.WAKELOCK_LIMIT }
        assertEquals("Chat", f.app)
        assertEquals("com.chat", f.pkg)
        assertEquals(Diagnosis.Fix.APP_INFO, f.fix)
        assertEquals(3.0, f.values["days"]!!, 0.0)
        assertEquals(20.0, f.values["measured"]!!, 0.0)
        assertEquals(5 * 3600.0, f.values["worst"]!!, 0.0)
    }

    @Test fun wakelockLimitListsAtMostTwoApps() {
        val list = (1..4).map { WakeLimit.Verdict("app$it", 2, 20, 3_600_000L * 3) to "App $it" }
        assertEquals(listOf("App 1", "App 2"), Diagnosis.run(input(wakeLimit = list)).map { it.app })
        assertTrue(Diagnosis.run(input()).none { it.kind == Kind.WAKELOCK_LIMIT })
    }

    @Test fun aThrottlingAppIsNamedWithTheNumbersBehindIt() {
        val a = Thermal.AppHeat("com.game", 300, 38.0, 44.0, 6800.0, throttledMinutes = 45, episodes = 4, episodeDays = 3, runs = emptyList())
        val f = Diagnosis.run(input().copy(throttlers = listOf(a to "Game"))).single { it.kind == Kind.THROTTLING_APP }
        assertEquals("Game", f.app)
        assertEquals("com.game", f.pkg)
        assertEquals(Diagnosis.Severity.WARN, f.severity)
        assertEquals(4.0, f.values["episodes"]!!, 0.0)
        assertEquals(3.0, f.values["days"]!!, 0.0)
        assertEquals(45 * 60.0, f.values["seconds"]!!, 0.0)
        assertEquals(44.0, f.values["temp"]!!, 0.0)
        assertTrue(Diagnosis.run(input()).none { it.kind == Kind.THROTTLING_APP })
    }

    @Test fun throttlingAppsAreListedTwoAtMost() {
        val list = (1..3).map { Thermal.AppHeat("app$it", 100, 38.0, 42.0, null, 30, 3, 2, emptyList()) to "App $it" }
        assertEquals(listOf("App 1", "App 2"), Diagnosis.run(input().copy(throttlers = list)).map { it.app })
    }

    @Test fun dozeAlarmNamesTheAppAndItsInterval() {
        val c = Schedule.Costly("com.chat", 15 * 60_000L, 32)
        val f = Diagnosis.run(input(dozeAlarms = listOf(c to "Chat"))).single { it.kind == Kind.DOZE_ALARM }
        assertEquals("Chat", f.app)
        assertEquals("com.chat", f.pkg)
        assertEquals(Diagnosis.Severity.WARN, f.severity)
        assertEquals(Diagnosis.Fix.APP_INFO, f.fix)
        assertEquals(900.0, f.values["interval"]!!, 0.0)
        assertEquals(32.0, f.values["tonight"]!!, 0.0)
    }

    @Test fun dozeAlarmListsAtMostTwoApps() {
        val list = (1..3).map { Schedule.Costly("app$it", it * 60_000L, 10) to "App $it" }
        assertEquals(listOf("App 1", "App 2"), Diagnosis.run(input(dozeAlarms = list)).map { it.app })
        assertTrue(Diagnosis.run(input()).none { it.kind == Kind.DOZE_ALARM })
    }

    @Test fun unusualMobileDataIsAWarningAndReplacesTheBackgroundDataFinding() {
        val usual = mapOf("com.cam" to Unusual.Usual(median = 40e6, max = 120e6, days = 10))
        val cam = app("com.cam", "Cam", bg = 800_000_000).copy(mobileBytes = 900_000_000)
        val f = Diagnosis.run(input(apps = listOf(cam)).copy(usualData = usual))
        assertEquals(listOf(Kind.UNUSUAL_DATA), f.map { it.kind })
        assertEquals(Diagnosis.Severity.WARN, f.single().severity)
        // Over Wi-Fi it may be a download the user started: told, but no alarm.
        val wifi = Diagnosis.run(input(apps = listOf(cam.copy(mobileBytes = 0, wifiBytes = 900_000_000, backgroundBytes = 0))).copy(usualData = usual))
        assertEquals(Diagnosis.Severity.INFO, wifi.single { it.kind == Kind.UNUSUAL_DATA }.severity)
        // Without a known normal day nothing is called unusual.
        assertTrue(Diagnosis.run(input(apps = listOf(cam))).none { it.kind == Kind.UNUSUAL_DATA })
    }
}
