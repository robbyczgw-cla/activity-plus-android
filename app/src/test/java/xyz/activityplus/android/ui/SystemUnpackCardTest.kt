package xyz.activityplus.android.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.SystemUnpacker
import xyz.activityplus.android.core.SystemUnpacker.Area
import xyz.activityplus.android.core.SystemUnpacker.AreaSummary
import xyz.activityplus.android.data.SystemUnpackLoader.State
import xyz.activityplus.android.ui.screens.SystemUnpackContent

/** "Inside System & Play Services" card, in every state a user can meet. */
class SystemUnpackCardTest : CardTest() {
    @Test fun loadingStateShowsLoadingNote() {
        show { SystemUnpackContent(state = null, onPro = {}) }
        shown(str(R.string.sysunpack_title))
        shown(str(R.string.loading))
    }

    @Test fun needsGrantExplainsRequirementAndOpensPro() {
        var clicked = false
        show { SystemUnpackContent(state = State.NeedsGrant, onPro = { clicked = true }) }
        shown(str(R.string.sysunpack_needs_grant))
        val setUp = str(R.string.es_set_up) + " ›"
        shown(setUp)
        rule.onNodeWithText(setUp).performClick()
        assertTrue(clicked)
    }

    @Test fun failedStateShowsErrorNote() {
        show { SystemUnpackContent(state = State.Failed, onPro = {}) }
        shown(str(R.string.sysunpack_failed))
    }

    @Test fun quietResultShowsQuietMessage() {
        val quiet = SystemUnpacker.Result(
            areas = listOf(AreaSummary(Area.LOCATION, 25_000L, 1, 1L, 25_000L, 0L, "NlpWakeLock", 25_000L)),
            totalMs = 25_000L,
            gmsMs = 25_000L,
            systemMs = 0L,
            onBatteryMs = 3_600_000L,
            gmsUidFound = true,
        )
        show { SystemUnpackContent(state = State.Ready(quiet), onPro = {}) }
        shown(str(R.string.sysunpack_quiet))
        absent(str(R.string.sysunpack_area_location))
    }

    @Test fun readyStateListsTopFiveWithDeepLinksAndOtherRawTag() {
        val areas = listOf(
            AreaSummary(Area.LOCATION, 600_000L, 3, 20L, 540_000L, 60_000L, "NlpCollectorWakeLock", 400_000L),
            AreaSummary(Area.SYNC, 300_000L, 2, 8L, 300_000L, 0L, "SyncLoopWakeLock", 200_000L),
            AreaSummary(Area.NEARBY, 180_000L, 2, 5L, 120_000L, 60_000L, "FastPairScanner", 120_000L),
            AreaSummary(Area.MESSAGING, 120_000L, 1, 4L, 120_000L, 0L, "GCM_LIB", 120_000L),
            AreaSummary(Area.OTHER, 90_000L, 2, 3L, 0L, 90_000L, "VendorCustomLock", 70_000L, listOf(SystemUnpacker.TagTime("VendorCustomLock", 70_000L))),
            AreaSummary(Area.AUDIO_MEDIA, 60_000L, 1, 1L, 0L, 60_000L, "AudioMix", 60_000L),
        )
        val total = areas.sumOf { it.wakelockMs } // 1_350_000 ms (22 min 30 s)
        val gms = areas.sumOf { it.fromGmsMs } // 1_080_000 ms (18 min)
        val sys = areas.sumOf { it.fromSystemMs } // 270_000 ms (4 min 30 s)
        val result = SystemUnpacker.Result(
            areas = areas,
            totalMs = total,
            gmsMs = gms,
            systemMs = sys,
            onBatteryMs = 14_400_000L,
            gmsUidFound = true,
        )

        show { SystemUnpackContent(state = State.Ready(result), onPro = {}) }

        shown(str(R.string.sysunpack_total))
        shown(str(R.string.sysunpack_split, Format.duration(gms / 1000), Format.duration(sys / 1000)))
        shownPart(str(R.string.sysunpack_area_location))
        shownPart(str(R.string.sysunpack_area_sync))
        shownPart(str(R.string.sysunpack_area_nearby))
        shownPart(str(R.string.sysunpack_area_messaging))
        shownPart(str(R.string.sysunpack_area_other))
        absent(str(R.string.sysunpack_area_audio))

        shown(str(R.string.sysunpack_of_battery, Format.percent(total / 14_400_000.0), Format.duration(14_400)))

        // The largest area is open, the others open with a tap, one at a time.
        shown(str(R.string.sysunpack_hint_location))
        shown(str(R.string.sysunpack_open_location) + " ›")
        absent(str(R.string.sysunpack_open_sync))
        rule.onNodeWithText(str(R.string.sysunpack_area_sync), useUnmergedTree = true).performClick()
        shown(str(R.string.sysunpack_open_sync) + " ›")
        absent(str(R.string.sysunpack_open_location))
        rule.onNodeWithText(str(R.string.sysunpack_area_other), useUnmergedTree = true).performClick()
        shown(str(R.string.sysunpack_hint_other))
        shown("VendorCustomLock")
        shown(plural(R.plurals.sysunpack_more, 1, 1))
        shown(str(R.string.sysunpack_note))
    }

    @Test fun jobsOfOtherAppsNameTheApp() {
        val jobs = AreaSummary(Area.APP_JOBS, 90_000L, 1, 1L, 0L, 90_000L, "x", 90_000L, packages = listOf("com.maker.updater"))
        show { SystemUnpackContent(State.Ready(SystemUnpacker.Result(listOf(jobs), 90_000L, 0L, 90_000L, null)), onPro = {}) }
        shown(str(R.string.sysunpack_started_by, "com.maker.updater"))
    }

    @Test fun aSmallShareOfTheBatteryTimeIsNotZero() {
        val doze = AreaSummary(Area.DOZE, 270_000L, 1, 1L, 0L, 270_000L, "deviceidle_maint", 270_000L)
        show { SystemUnpackContent(State.Ready(SystemUnpacker.Result(listOf(doze), 270_000L, 0L, 270_000L, 63_190_117L)), onPro = {}) }
        shown(str(R.string.sysunpack_of_battery, Format.number(0.4, 1) + " %", Format.duration(63_190)))
    }
}
