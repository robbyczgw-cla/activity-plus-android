package xyz.activityplus.android.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.data.HistoryStore.Row
import xyz.activityplus.android.ui.screens.HistoryMetric
import xyz.activityplus.android.ui.screens.HistorySlice
import xyz.activityplus.android.ui.screens.HistorySpan
import xyz.activityplus.android.ui.screens.HistorySummary
import xyz.activityplus.android.ui.screens.HistoryZoom
import xyz.activityplus.android.ui.screens.historyChartDescription

class HistoryRangeCardsTest : CardTest() {
    private val span = HistorySpan(0, 10 * HistorySpan.MINUTE)

    @Test fun anIsolatedPointInHistoryIsAnnouncedAsAValue() {
        val row = Row(0, 0.4, null, 25.0, true, 0.5, 0.0, 0.0, null, 0, true, null)
        val slice = HistorySlice.read(listOf(row), span, HistoryMetric.LEVEL)
        val values = slice.points.mapNotNull { it.value }
        val subject = str(R.string.metric_level)
        show { Text(historyChartDescription(subject, values) { Format.percent(it) }) }
        shown(str(R.string.a11y_label_value, subject, Format.percent(0.4)))
        absent(str(R.string.a11y_chart_empty, subject))
    }

    @Test fun aGapHasAnExplanationAndAWayBack() {
        val zoom = span.select(3f..6f)
        val slice = HistorySlice.read(emptyList(), zoom, HistoryMetric.LEVEL)
        var reset: HistorySpan? = null
        show {
            HistoryZoom(span, zoom) { reset = it }
            HistorySummary(slice, false)
        }
        shown(str(R.string.hist_zoom_empty))
        absent(str(R.string.hist_zoom_battery))
        rule.onNodeWithText(str(R.string.hist_zoom_reset)).performClick()
        assertEquals(span, reset)
    }

    @Test fun aChargeIsShownAsTwoLevelsWithTimeChargingAndMissingMinutes() {
        val start = Row(0, 0.4, null, 25.0, true, 0.5, 0.0, 0.0, null, 0, true, null)
        val rows = listOf(start, start.copy(ts = span.last, level = 0.5))
        val slice = HistorySlice.read(rows, span, HistoryMetric.POWER)
        show { HistorySummary(slice, true) }
        shown(str(R.string.hist_zoom_levels, Format.percent(0.4), Format.percent(0.5)))
        shown(str(R.string.status_charging))
        shown(str(R.string.hist_zoom_gaps))
        shown(Format.temperature(25.0, true).toString())
    }
}
