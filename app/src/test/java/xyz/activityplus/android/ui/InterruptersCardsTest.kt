package xyz.activityplus.android.ui

import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Interrupters
import xyz.activityplus.android.core.Interrupters.Count
import xyz.activityplus.android.ui.screens.InterruptersContent

/** "Who interrupts you" on the Apps page, in every state a user can meet. */
class InterruptersCardsTest : CardTest() {
    private val reporting = Interrupters.Tally(mapOf("d0" to mapOf("chat" to Count("chat", 2, 0))), events = 2, usedDays = 7)
    private val silentWeek = Interrupters.Tally(emptyMap(), events = 0, usedDays = 6)

    @Test fun withoutUsageAccessSaysWhatItNeeds() {
        show { InterruptersContent(access = false, rows = emptyList(), week = null, days = 1) }
        shown(str(R.string.irq_title))
        shown(str(R.string.irq_needs_access))
        shown(str(R.string.access_button))
    }

    @Test fun whileTheWeekLoadsSaysSo() {
        show { InterruptersContent(access = true, rows = emptyList(), week = null, days = 1) }
        shown(str(R.string.loading))
    }

    @Test fun aQuietDayOnAPhoneThatReportsSaysNothingInterrupted() {
        show { InterruptersContent(access = true, rows = emptyList(), week = reporting, days = 1) }
        shown(str(R.string.irq_none_today))
        absent(plural(R.plurals.irq_not_reported, 6, 6))
    }

    @Test fun daysOfUseWithoutAnyEventDoNotClaimSilence() {
        show { InterruptersContent(access = true, rows = emptyList(), week = silentWeek, days = 7) }
        shown(plural(R.plurals.irq_not_reported, 6, 6))
        absent(str(R.string.irq_none_today))
    }

    @Test fun tooFewDaysToTellSaysSo() {
        show { InterruptersContent(access = true, rows = emptyList(), week = Interrupters.Tally.EMPTY, days = 1) }
        shown(str(R.string.irq_too_early))
    }

    @Test fun listsTheTopFiveWithScreenOnsAndTheSettingsButton() {
        val rows = (1..7).map { Count("app$it", 20 - it, if (it == 1) 3 else 0) }
        show { InterruptersContent(access = true, rows = rows, week = reporting, days = 7, labels = rows.associate { it.pkg to "App ${it.pkg}" }) }
        shown("App app1")
        shown("App app5")
        absent("App app6")
        shown(plural(R.plurals.irq_times, 19, 19))
        shown(plural(R.plurals.irq_row_screen, 3, 3))
        shown(plural(R.plurals.irq_more, 2, 2))
        shown(str(R.string.irq_fix, "App app1"))
        shown(str(R.string.irq_screen_note, (Interrupters.SCREEN_ON_WINDOW_MS / 1000).toInt()))
    }
}
