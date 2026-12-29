package xyz.activityplus.android.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.StatLine
import xyz.activityplus.android.ui.rememberLoaded
import xyz.activityplus.android.ui.theme.Metric

@Composable
internal fun historyDates(span: HistorySpan): String {
    val context = LocalContext.current
    return remember(context, span) {
        DateUtils.formatDateRange(
            context, span.first, span.last,
            DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH,
        )
    }
}

/** Only the readout follows the drag. Rebuild the chart once, on release, from the cached minutes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryZoom(whole: HistorySpan, zoom: HistorySpan, onZoom: (HistorySpan) -> Unit) {
    var offsets by remember(whole, zoom) {
        mutableStateOf(whole.offsetsOf(zoom))
    }
    val preview = whole.select(offsets)
    val dates = historyDates(preview)
    val label = stringResource(R.string.hist_zoom_title)
    RangeSlider(
        value = offsets, valueRange = whole.offsets, onValueChange = { offsets = it },
        onValueChangeFinished = {
            val selected = whole.select(offsets)
            // Even when rounding leaves the selection unchanged, keep the handles
            // on distinct minutes and at the positions the chart actually represents.
            offsets = whole.offsetsOf(selected)
            onZoom(selected)
        },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$label, $dates" },
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (zoom == whole && preview == whole) {
            Note(stringResource(R.string.hist_zoom_hint))
        } else {
            Text(dates, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { onZoom(whole) }) { Text(stringResource(R.string.hist_zoom_reset)) }
        }
    }
}

@Composable
internal fun HistorySummary(slice: HistorySlice, fahrenheit: Boolean) {
    val context = LocalContext.current
    Card {
        CardHeader(stringResource(R.string.hist_zoom_title), Metric.Cpu, Icons.Outlined.Timelapse)
        Note(historyDates(slice.span), Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        val first = slice.first
        val last = slice.last
        if (first == null || last == null) {
            Note(stringResource(R.string.hist_zoom_empty))
            return@Card
        }
        // Always show the observed levels, even if a charger was connected or the phone slept.
        // Neither the difference nor the time spent in the foreground establishes energy use.
        val levels = if (first.ts == last.ts) Format.percent(first.level)
            else stringResource(R.string.hist_zoom_levels, Format.percent(first.level), Format.percent(last.level))
        StatLine(stringResource(R.string.hist_zoom_battery), levels, Metric.Energy)
        if (slice.chargingMinutes > 0) {
            StatLine(stringResource(R.string.status_charging), duration(slice.chargingMinutes))
        }
        StatLine(stringResource(R.string.session_screen_on), duration(slice.screenMinutes))
        slice.topApp?.let { pkg ->
            val name = rememberLoaded(context, pkg) { appName(context, pkg, emptyMap()) }
            StatLine(stringResource(R.string.hist_zoom_top), "${name ?: pkg} · ${duration(slice.topMinutes)}")
        }
        slice.hottest?.let { hot ->
            val time = eventTime(context, hot.ts, slice.span.minutes > 24 * 60)
            StatLine(stringResource(R.string.hist_zoom_hot), "${Format.temperature(hot.tempC, fahrenheit)} · $time")
        }
        if (slice.throttledMinutes > 0) {
            StatLine(stringResource(R.string.th_detail_throttled), duration(slice.throttledMinutes), Metric.Heat)
        }
        if (slice.missing > 0) {
            StatLine(stringResource(R.string.hist_zoom_gaps), duration(slice.missing), Metric.Warn)
        }
        Note(stringResource(R.string.hist_zoom_basis), Modifier.padding(top = 8.dp))
    }
}

private fun duration(minutes: Int) = Format.duration(minutes * 60L)
