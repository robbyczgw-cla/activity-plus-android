package xyz.activityplus.android.ui

import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.HistoryEvents
import xyz.activityplus.android.ui.Fixtures.NOW
import xyz.activityplus.android.ui.screens.CrashAccess
import xyz.activityplus.android.ui.screens.HistoryEventData
import xyz.activityplus.android.ui.screens.HistoryEventsCard

/** The event list under the history chart, without events, without the grant and without a chart. */
class HistoryEventsCardTest : CardTest() {
    private val hour = 3_600_000L

    private fun card(data: HistoryEventData?, chartFrom: Long? = NOW - 24 * hour) =
        show { HistoryEventsCard(data, chartFrom, withDate = true, onSelect = {}, onPro = {}) }

    private fun phoneAction(t: Long) = HistoryEvents.Action(t, null, "NIGHT")

    @Test fun whileLoading() {
        card(null)
        shown(str(R.string.loading))
    }

    @Test fun noEventsAndNoGrantSayBothAndOfferTheWayToThePage() {
        card(HistoryEventData(emptyList(), CrashAccess.NO_GRANT))
        shown(str(R.string.hev_none))
        shown(str(R.string.hev_crash_grant))
        shown(str(R.string.exits_pro))
    }

    @Test fun noEventsWithTheGrantSayNothingAboutIt() {
        card(HistoryEventData(emptyList(), CrashAccess.OK))
        shown(str(R.string.hev_none))
        absent(str(R.string.hev_crash_grant))
        absent(str(R.string.exits_pro))
    }

    @Test fun androidTenSaysCrashesAreNotRecorded() {
        card(HistoryEventData(emptyList(), CrashAccess.UNSUPPORTED))
        shown(str(R.string.hev_crash_old))
        absent(str(R.string.exits_pro))
    }

    @Test fun eventsWithoutAChartAreListedWithASentence() {
        card(HistoryEventData(listOf(phoneAction(NOW - hour)), CrashAccess.OK), chartFrom = null)
        shown(str(R.string.hev_no_chart))
        shown(str(R.string.hev_action_phone))
        shown(str(R.string.hev_kind_action))
        absent(str(R.string.hev_none))
    }

    @Test fun aLongListEndsWithHowManyMore() {
        val events = (1..11).map { phoneAction(NOW - it * hour) }.sortedBy { it.time }
        card(HistoryEventData(events, CrashAccess.OK))
        shown(plural(R.plurals.hev_more, 3, 3))
    }

    @Test fun eventsBeforeTheChartSayWhereTheHistoryStarts() {
        val events = listOf(HistoryEvents.Heat(NOW - 20 * hour, null, 600_000, false), phoneAction(NOW - hour))
        card(HistoryEventData(events, CrashAccess.OK), chartFrom = NOW - 10 * hour)
        // The time is formatted by Android; the words before it are enough.
        shownPart(str(R.string.hev_before_chart, "\u0000").substringBefore("\u0000").trim())
        shown(str(R.string.hev_kind_heat))
    }
}
