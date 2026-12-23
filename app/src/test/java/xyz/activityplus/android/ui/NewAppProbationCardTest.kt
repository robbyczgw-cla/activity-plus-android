package xyz.activityplus.android.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.NewAppProbation.Entry
import xyz.activityplus.android.core.NewAppProbation.Flag
import xyz.activityplus.android.core.NewAppProbation.FlagKind
import xyz.activityplus.android.core.NewAppProbation.Signal
import xyz.activityplus.android.core.NewAppProbation.Status
import xyz.activityplus.android.ui.screens.NewAppProbationContent

/** 72-hour new-app probation card in every state a user can meet. */
class NewAppProbationCardTest : CardTest() {

    @Test fun emptyListRendersNothing() {
        show {
            NewAppProbationContent(
                entries = emptyList(),
                hasProGrant = true,
                onOpenApp = {},
                onDismiss = {},
                onPro = {},
            )
        }
        absent(str(R.string.prob_title))
    }

    @Test fun watchingEntryShowsDayBadgeAndNoDoneButton() {
        val entry = Entry(
            pkg = "com.example.watch",
            label = "Fresh App",
            installedMillis = 1_000L,
            hoursInstalled = 30L,
            status = Status.WATCHING,
            flags = emptyList(),
        )
        show {
            NewAppProbationContent(
                entries = listOf(entry),
                hasProGrant = true,
                onOpenApp = {},
                onDismiss = {},
                onPro = {},
            )
        }
        shown(str(R.string.prob_title))
        shown(str(R.string.prob_caption))
        shown("Fresh App")
        shown(str(R.string.prob_badge_day, 2))
        shown(str(R.string.prob_watching_summary))
        absent(str(R.string.prob_done))
        absent(str(R.string.prob_pro_note))
    }

    @Test fun notableEntryShowsFlagsOpensAppAndDismisses() {
        val entry = Entry(
            pkg = "com.example.chat",
            label = "Chatter",
            installedMillis = 2_000L,
            hoursInstalled = 80L,
            status = Status.READY_NOTABLE,
            flags = listOf(
                Flag(FlagKind.HIGH_WAKEUPS, 64.0),
                Flag(FlagKind.CRASHES, 3.0),
                Flag(FlagKind.HEAVY_BG_DATA, 75_000_000.0),
            ),
        )
        var opened: String? = null
        var dismissed: Entry? = null
        show {
            NewAppProbationContent(
                entries = listOf(entry),
                hasProGrant = true,
                onOpenApp = { opened = it },
                onDismiss = { dismissed = it },
                onPro = {},
            )
        }
        shown("Chatter")
        shown(str(R.string.prob_badge_checkin))
        shownPart(plural(R.plurals.prob_flag_wakeups, 64, 64))
        shownPart(plural(R.plurals.prob_flag_crashes, 3, 3))
        shownPart(str(R.string.prob_flag_data, Format.bytes(75_000_000L).toString()))

        rule.onNodeWithText("Chatter").performClick()
        assertEquals("com.example.chat", opened)

        rule.onNodeWithText(str(R.string.prob_done)).performClick()
        assertEquals(entry, dismissed)
    }

    @Test fun quietEntryShowsQuietBadgeAndHonestSummary() {
        val entry = Entry(
            pkg = "com.example.notes",
            label = "Notes",
            installedMillis = 3_000L,
            hoursInstalled = 96L,
            status = Status.READY_QUIET,
            flags = emptyList(),
            measured = setOf(Signal.DATA, Signal.CRASHES),
        )
        show {
            NewAppProbationContent(
                entries = listOf(entry),
                hasProGrant = true,
                onOpenApp = {},
                onDismiss = {},
                onPro = {},
            )
        }
        shown("Notes")
        shown(str(R.string.prob_badge_quiet))
        shownPart(str(R.string.prob_quiet_summary))
        shownPart(str(R.string.prob_checked, str(R.string.prob_sig_crashes) + ", " + str(R.string.prob_sig_data)))
        shown(str(R.string.prob_done))
    }

    @Test fun capsListAtFiveAndShowsProNoteWithoutGrant() {
        val entries = (1..7).map { i ->
            Entry(
                pkg = "com.example.app$i",
                label = "App $i",
                installedMillis = 10_000L + i,
                hoursInstalled = 20L,
                status = Status.WATCHING,
                flags = emptyList(),
            )
        }
        var proClicked = false
        show {
            NewAppProbationContent(
                entries = entries,
                hasProGrant = false,
                onOpenApp = {},
                onDismiss = {},
                onPro = { proClicked = true },
            )
        }
        shown("App 1")
        shown("App 5")
        absent("App 6")
        shown(plural(R.plurals.prob_more, 2, 2))
        shown(str(R.string.prob_pro_note))
        rule.onNodeWithText(str(R.string.prob_pro_action)).performClick()
        assertTrue(proClicked)
    }

    @Test fun anUnmeasuredAppIsNotCalledQuiet() {
        val entry = Entry("com.example.x", "Unknown", 1L, 80L, Status.READY_UNMEASURED, emptyList())
        show { NewAppProbationContent(listOf(entry), hasProGrant = false, onOpenApp = {}, onDismiss = {}, onPro = {}) }
        shown(str(R.string.prob_badge_unmeasured))
        shown(str(R.string.prob_unmeasured_summary))
        absent(str(R.string.prob_badge_quiet))
        shown(str(R.string.prob_done))
    }
}
