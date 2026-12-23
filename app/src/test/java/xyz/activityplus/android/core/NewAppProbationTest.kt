package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.core.NewAppProbation.AppSignals
import xyz.activityplus.android.core.NewAppProbation.FlagKind
import xyz.activityplus.android.core.NewAppProbation.Status

class NewAppProbationTest {
    private val now = 1_700_000_000_000L
    private val hour = NewAppProbation.HOUR_MS
    private val day = NewAppProbation.DAY_MS

    @Test fun excludesOwnSyntheticDismissedInvalidAndOldApps() {
        val goodInstall = now - 80 * hour
        val dismissedInstall = now - 90 * hour
        val apps = listOf(
            AppSignals("xyz.activityplus.android", "Activity+", goodInstall),
            AppSignals("#system", "Android system", goodInstall),
            AppSignals("", "Blank", goodInstall),
            AppSignals("com.future.app", "Future", now + 1000L),
            AppSignals("com.zero.app", "Zero", 0L),
            AppSignals("com.old.app", "Old", now - 14 * day - 1L),
            AppSignals("com.dismissed.app", "Dismissed", dismissedInstall),
            AppSignals("com.reinstalled.app", "Reinstalled", goodInstall),
            AppSignals("com.boundary.app", "Boundary", now - 14 * day),
        )
        val dismissed = setOf(
            NewAppProbation.dismissKey("com.dismissed.app", dismissedInstall),
            // Old install timestamp for a reinstalled app must not suppress the new install.
            NewAppProbation.dismissKey("com.reinstalled.app", dismissedInstall),
        )
        val entries = NewAppProbation.evaluate(apps, now, dismissed = dismissed, ownPackage = "xyz.activityplus.android")
        assertEquals(listOf("com.reinstalled.app", "com.boundary.app"), entries.map { it.pkg })
    }

    @Test fun watchingAppsNeverEmitFlagsBefore72Hours() {
        val apps = listOf(
            AppSignals(
                pkg = "com.fresh.app",
                label = "Fresh",
                installedMillis = now - 71 * hour,
                settledWakeupsPerDay = 500.0,
                settledWakelockMinPerDay = 120.0,
                settledBgMahPerDay = 200.0,
                bgSensorsAfterDayOne = 20,
                crashes = 10,
                notificationsPerDay = 80.0,
                bgDataBytesPerDay = 500_000_000.0,
            ),
            AppSignals(pkg = "com.justnow.app", label = "JustNow", installedMillis = now - 2 * hour),
        )
        val entries = NewAppProbation.evaluate(apps, now)
        assertEquals(2, entries.size)
        assertTrue(entries.all { it.status == Status.WATCHING && it.flags.isEmpty() })
        assertEquals(listOf("com.justnow.app", "com.fresh.app"), entries.map { it.pkg })
        assertEquals(2L, entries[0].hoursInstalled)
        assertEquals(71L, entries[1].hoursInstalled)
    }

    @Test fun dayOfProbationMapsHoursToDaysOneThroughThree() {
        assertEquals(1, NewAppProbation.dayOfProbation(0))
        assertEquals(1, NewAppProbation.dayOfProbation(23))
        assertEquals(2, NewAppProbation.dayOfProbation(24))
        assertEquals(2, NewAppProbation.dayOfProbation(47))
        assertEquals(3, NewAppProbation.dayOfProbation(48))
        assertEquals(3, NewAppProbation.dayOfProbation(71))
    }

    @Test fun belowEveryThresholdIsReadyQuiet() {
        val app = AppSignals(
            pkg = "com.quiet.app",
            label = "Quiet",
            installedMillis = now - 72 * hour,
            settledWakeupsPerDay = 49.9,
            settledWakelockMinPerDay = 19.9,
            settledBgMahPerDay = 29.9,
            bgSensorsAfterDayOne = 2,
            crashes = 1,
            notificationsPerDay = 14.9,
            bgDataBytesPerDay = 49_999_999.0,
            measured = NewAppProbation.Signal.entries.toSet(),
        )
        val entry = NewAppProbation.evaluate(listOf(app), now).single()
        assertEquals(Status.READY_QUIET, entry.status)
        assertEquals(72L, entry.hoursInstalled)
        assertTrue(entry.flags.isEmpty())
    }

    @Test fun exactThresholdsTriggerAllSevenFlags() {
        val app = AppSignals(
            pkg = "com.busy.app",
            label = "Busy",
            installedMillis = now - 72 * hour,
            settledWakeupsPerDay = 50.0,
            settledWakelockMinPerDay = 20.0,
            settledBgMahPerDay = 30.0,
            bgSensorsAfterDayOne = 3,
            crashes = 2,
            notificationsPerDay = 15.0,
            bgDataBytesPerDay = 50_000_000.0,
        )
        val entry = NewAppProbation.evaluate(listOf(app), now).single()
        assertEquals(Status.READY_NOTABLE, entry.status)
        val byKind = entry.flags.associate { it.kind to it.value }
        assertEquals(FlagKind.entries.toSet(), byKind.keys)
        assertEquals(50.0, byKind[FlagKind.HIGH_WAKEUPS]!!, 1e-9)
        assertEquals(20.0, byKind[FlagKind.LONG_WAKELOCKS]!!, 1e-9)
        assertEquals(30.0, byKind[FlagKind.HEAVY_BG_BATTERY]!!, 1e-9)
        assertEquals(3.0, byKind[FlagKind.BG_SENSOR]!!, 1e-9)
        assertEquals(2.0, byKind[FlagKind.CRASHES]!!, 1e-9)
        assertEquals(15.0, byKind[FlagKind.NOISY_NOTIFICATIONS]!!, 1e-9)
        assertEquals(50_000_000.0, byKind[FlagKind.HEAVY_BG_DATA]!!, 1e-9)
    }

    @Test fun nonFiniteValuesDoNotTriggerFlags() {
        val app = AppSignals(
            pkg = "com.nan.app",
            label = "NaN",
            installedMillis = now - 100 * hour,
            settledWakeupsPerDay = Double.NaN,
            settledWakelockMinPerDay = Double.POSITIVE_INFINITY,
            settledBgMahPerDay = Double.NaN,
            notificationsPerDay = Double.POSITIVE_INFINITY,
            bgDataBytesPerDay = Double.NaN,
            measured = setOf(NewAppProbation.Signal.DATA),
        )
        val entry = NewAppProbation.evaluate(listOf(app), now).single()
        assertEquals(Status.READY_QUIET, entry.status)
        assertTrue(entry.flags.isEmpty())
    }

    @Test fun sortsNotableByFlagCountThenQuietThenWatchingNewestFirst() {
        val apps = listOf(
            AppSignals("watch.older", "WatchOlder", now - 50 * hour),
            AppSignals("watch.newer", "WatchNewer", now - 10 * hour),
            AppSignals("quiet.older", "QuietOlder", now - 120 * hour, measured = setOf(NewAppProbation.Signal.DATA)),
            AppSignals("quiet.newer", "QuietNewer", now - 80 * hour, measured = setOf(NewAppProbation.Signal.DATA)),
            AppSignals("unmeasured", "Unmeasured", now - 90 * hour),
            AppSignals("notable.one", "OneFlag", now - 75 * hour, crashes = 2),
            AppSignals("notable.two.older", "TwoFlagsOld", now - 100 * hour, crashes = 3, bgSensorsAfterDayOne = 4),
            AppSignals("notable.two.newer", "TwoFlagsNew", now - 80 * hour, crashes = 2, settledWakeupsPerDay = 60.0),
        )
        val entries = NewAppProbation.evaluate(apps, now)
        assertEquals(
            listOf(
                "notable.two.newer",
                "notable.two.older",
                "notable.one",
                "quiet.newer",
                "quiet.older",
                "unmeasured",
                "watch.newer",
                "watch.older",
            ),
            entries.map { it.pkg },
        )
    }

    @Test fun nothingMeasuredIsNotQuiet() {
        val entry = NewAppProbation.evaluate(listOf(AppSignals("com.dark.app", "Dark", now - 80 * hour)), now).single()
        assertEquals(Status.READY_UNMEASURED, entry.status)
    }
}
