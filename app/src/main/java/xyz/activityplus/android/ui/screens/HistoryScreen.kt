package xyz.activityplus.android.ui.screens

import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import xyz.activityplus.android.core.Ticks
import xyz.activityplus.android.ui.components.ScrollChips
import xyz.activityplus.android.ui.components.Segmented
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.ChartText
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.HistoryEvents
import xyz.activityplus.android.data.Settings
import xyz.activityplus.android.ui.AppIcon
import xyz.activityplus.android.ui.app
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Meter
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.rememberChartWords
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.rememberLoaded
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.rememberResumes
import xyz.activityplus.android.ui.rememberSettings
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.Metric
import java.text.DateFormat
import java.util.Date
import kotlin.math.ceil
import kotlin.math.roundToInt
import xyz.activityplus.android.ui.theme.forGraphic

enum class HistoryMetric(val color: Color) {
    LEVEL(Metric.Energy), POWER(Metric.Energy), TEMPERATURE(Metric.Heat),
    MEMORY(Metric.Memory), NETWORK(Metric.Network), CLOCK(Metric.Cpu),
}

enum class HistoryRange(val hours: Int) { H12(12), H24(24), D7(24 * 7), D30(24 * 30) }

@Composable
fun HistoryScreen(onPro: () -> Unit = {}, initialMetric: HistoryMetric = HistoryMetric.POWER) {
    val settings = rememberSettings()
    var metric by rememberSaveable { mutableStateOf(initialMetric) }
    var range by rememberSaveable { mutableStateOf(HistoryRange.H24) }
    var refresh by remember { mutableIntStateOf(0) }
    val now = remember(range, refresh, rememberResumes()) { System.currentTimeMillis() }
    val from = now - range.hours * 3_600_000L
    val loaded = rememberLoadedResult(range, now) { app.history.samples(from, now) }
    val rows = loaded.valueOrNull
    val energyLoaded = rememberLoadedResult(range, now) {
        app.history.energy(ActivityPlusApp.dayKey(from), ActivityPlusApp.dayKey(now))
    }
    val energy = energyLoaded.valueOrNull
    val context = LocalContext.current
    val allEvents = rememberLoaded(range, now) { loadHistoryEvents(context, from, now) }
    // A young history fills the chart instead of hiding at its right edge.
    val whole = rows?.takeIf { it.size >= 2 }?.let {
        HistorySpan(it.first().ts / HistorySpan.MINUTE * HistorySpan.MINUTE, now / HistorySpan.MINUTE * HistorySpan.MINUTE)
    }
    var zoomStart by rememberSaveable(range) { mutableStateOf<Long?>(null) }
    var zoomEnd by rememberSaveable(range) { mutableStateOf<Long?>(null) }
    val zoom = whole?.let {
        val start = maxOf(zoomStart ?: it.first, it.first)
        val end = minOf(zoomEnd ?: it.last, it.last)
        if (start >= end) it else HistorySpan(start, end)
    }
    // Keep the previous chart in place for the brief time it takes to bin up to 43,200 rows on IO.
    val result = if (rows != null && zoom != null) {
        rememberLoadedResult(rows, refresh = zoom to metric) { HistorySlice.read(rows, zoom, metric) }
    } else null
    val slice = result?.valueOrNull
    val span = slice?.span
    val events = remember(allEvents, span, whole) {
        if (span == null || span == whole) allEvents
        else allEvents?.copy(events = allEvents.events.filter { it.time in span })
    }
    // Here, not in the chart: a row of the event list below selects a point too.
    var selected by remember(slice) { mutableStateOf<Int?>(null) }
    val withDate = range.hours > 12

    Screen(
        title = stringResource(R.string.tab_history), subtitle = stringResource(R.string.history_subtitle),
        action = {
            IconButton(onClick = { refresh++ }, enabled = loaded !is Loaded.Loading) {
                Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.sl_refresh))
            }
        },
    ) {
        item {
            Column {
                Segmented(HistoryRange.entries, range, { rangeLabel(it) }) { range = it }
                Spacer(Modifier.height(6.dp))
                ScrollChips(HistoryMetric.entries, metric, { metricLabel(it) }) { metric = it }
            }
        }
        item {
            Card {
                if (rows == null) {
                    LoadNote(loaded)
                } else if (rows.size < 2) {
                    Note(stringResource(R.string.history_empty))
                } else if (slice != null && whole != null && zoom != null) {
                    Chart(slice, settings, events?.events.orEmpty(), withDate, selected) { selected = it }
                    if (whole.minutes > 2) {
                        HistoryZoom(whole, zoom) {
                            zoomStart = it.first.takeUnless { t -> t == whole.first }
                            zoomEnd = it.last.takeUnless { t -> t == whole.last }
                        }
                    }
                } else if (result != null) {
                    LoadNote(result)
                }
            }
        }
        if (slice != null) item { HistorySummary(slice, settings.fahrenheit) }
        item {
            // Inside the page: Screen provides the scroll to its own items.
            val scrollTo = LocalScreenScroll.current
            HistoryEventsCard(events, span?.first, withDate, onPro = onPro, onSelect = { e ->
                if (span != null) {
                    selected = HistoryEvents.bucketOf(e.time, span.first, span.until, span.count)
                    // Item 0 is the page title, 1 the chips, 2 the chart.
                    scrollTo?.invoke(2)
                }
            })
        }
        // Not while it loads: the card would flash its note at every change of the range.
        // Per-app energy is stored only by calendar day and cannot follow an intra-day zoom.
        if (span == whole && (energy != null || energyLoaded is Loaded.Failed)) {
            item {
                Card {
                    CardHeader(stringResource(R.string.history_drain_title), Metric.Energy)
                    val day = DateFormat.getDateInstance(DateFormat.SHORT)
                    val dates = listOf(day.format(Date(from)), day.format(Date(now))).distinct().joinToString(" – ")
                    Note(stringResource(R.string.hist_zoom_days, dates), Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(8.dp))
                    if (energy == null) {
                        LoadNote(energyLoaded)
                        return@Card
                    }
                    if (energy.isEmpty()) Note(stringResource(R.string.es_history_drain_none))
                    val total = energy.sumOf { it.mwh }.coerceAtLeast(1.0)
                    energy.take(8).forEach { e ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(e.pkg, 28.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                val label = rememberLoaded(context, e.pkg) { appName(context, e.pkg, emptyMap()) }
                                Text(label ?: e.pkg, maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.height(3.dp))
                                Meter(e.mwh / total, Metric.Energy, height = 4.dp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(Format.energy(e.mwh).toString(), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
        item { Note(stringResource(R.string.hist_zoom_chart), Modifier.padding(horizontal = 4.dp)) }
    }
}

@Composable
private fun rangeLabel(r: HistoryRange) = stringResource(
    when (r) {
        HistoryRange.H12 -> R.string.range_12h
        HistoryRange.H24 -> R.string.range_24h
        HistoryRange.D7 -> R.string.range_7d
        HistoryRange.D30 -> R.string.range_30d
    }
)

@Composable
private fun metricLabel(m: HistoryMetric) = stringResource(
    when (m) {
        HistoryMetric.LEVEL -> R.string.metric_level
        HistoryMetric.POWER -> R.string.metric_power
        HistoryMetric.TEMPERATURE -> R.string.metric_temperature
        HistoryMetric.MEMORY -> R.string.metric_memory
        HistoryMetric.NETWORK -> R.string.metric_network
        HistoryMetric.CLOCK -> R.string.metric_clock
    }
)

private fun format(v: Double, m: HistoryMetric, s: Settings): String = when (m) {
    HistoryMetric.LEVEL, HistoryMetric.MEMORY, HistoryMetric.CLOCK -> Format.percent(v)
    HistoryMetric.POWER -> Format.watts(v).toString()
    HistoryMetric.TEMPERATURE -> Format.temperature(v, s.fahrenheit).toString()
    HistoryMetric.NETWORK -> Format.rate(v, s.bits).toString()
}

// History draws isolated points even when gaps leave too few values for a line.
@Composable
internal fun historyChartDescription(subject: String, values: List<Double>, format: (Double) -> String): String =
    if (values.size == 1) stringResource(R.string.a11y_label_value, subject, format(values.single()))
    else ChartText.describe(subject, values, format, rememberChartWords(), latest = false)

@Composable
private fun Chart(
    slice: HistorySlice, settings: Settings,
    events: List<HistoryEvents.Event>, withDate: Boolean, selected: Int?, onSelect: (Int?) -> Unit,
) {
    val context = LocalContext.current
    val m = slice.metric
    val from = slice.span.first
    val to = slice.span.until
    val count = slice.span.count
    val data = slice.points
    val values = remember(data) { data.mapNotNull { it.value } }
    val lo = if (m == HistoryMetric.TEMPERATURE) (values.minOrNull() ?: 0.0) - 2 else 0.0
    val hi = when (m) {
        HistoryMetric.LEVEL, HistoryMetric.MEMORY, HistoryMetric.CLOCK -> 1.0
        else -> (values.maxOrNull() ?: 1.0).let { if (it - lo < 1e-9) lo + 1 else it + (it - lo) * 0.1 }
    }
    val sel = selected?.let { data.getOrNull(it) }
    val muted = LocalSurfaces.current.muted
    val line = LocalSurfaces.current.line
    val stroke = m.color.forGraphic()

    // Events sit in a lane under the curve, never on it. One marker is as wide as its shape and its
    // count; events closer than that on the chart share a marker, so they stay readable on 30 days too.
    val measurer = rememberTextMeasurer()
    val countStyle = MaterialTheme.typography.labelSmall.copy(color = muted)
    val ticks = remember(measurer, countStyle, lo, hi, m, settings) {
        Ticks.between(lo, hi).map { it to measurer.measure(format(it, m, settings), countStyle) }
    }
    val cardColor = LocalSurfaces.current.card
    val density = LocalDensity.current
    val countSize = remember(measurer, countStyle) { measurer.measure("99", countStyle).size }
    val markR = with(density) { 5.dp.toPx() }
    val slotPx = with(density) { 2 * markR + 2.dp.toPx() + countSize.width + 6.dp.toPx() }
    var widthPx by remember { mutableIntStateOf(0) }
    val span = if (widthPx > 0) ceil(slotPx / (widthPx.toFloat() / (data.size - 1))).toInt().coerceAtLeast(1) else 1
    val markers = remember(events, from, to, count, span) { HistoryEvents.markers(events, from, to, count, span) }
    val laneDp = if (markers.isEmpty()) 0.dp else with(density) { maxOf(16.dp.toPx(), countSize.height + 4.dp.toPx()).toDp() }
    val here = HistoryEvents.at(markers, selected)
    val kindColors = HistoryEvents.Kind.entries.associateWith { kindColor(it) }

    // For a screen reader: what the chart shows as a whole, the inspected point with its events, and
    // actions to step through the points and the events, since touch and drag are the only other way.
    val subject = stringResource(R.string.a11y_history_subject, metricLabel(m), historyDates(slice.span))
    val overview = historyChartDescription(subject, values) { format(it, m, settings) } +
        if (markers.isEmpty()) "" else ". " + pluralStringResource(R.plurals.a11y_hev_count, markers.sumOf { it.events.size }, markers.sumOf { it.events.size })
    val pointText = sel?.let {
        stringResource(
            R.string.a11y_chart_point,
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it.start)),
            it.value?.let { v -> format(v, m, settings) } ?: "–",
        ) + (here?.events?.joinToString("") { e -> ". " + eventLine(context, e, withDate) } ?: "")
    }
    val previous = stringResource(R.string.a11y_chart_prev)
    val next = stringResource(R.string.a11y_chart_next)
    val previousEvent = stringResource(R.string.a11y_hev_prev)
    val nextEvent = stringResource(R.string.a11y_hev_next)

    // Header: the inspected point, or the range's average and peak.
    if (sel != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(sel.start)),
                    color = muted, style = MaterialTheme.typography.bodySmall,
                )
                Text(sel.value?.let { format(it, m, settings) } ?: "–", style = MaterialTheme.typography.headlineLarge)
            }
            IconButton(onClick = { onSelect(null) }) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.interruption_dismiss))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 28.dp)) {
            if (sel.app != null) {
                AppIcon(sel.app, 20.dp)
                Spacer(Modifier.width(6.dp))
                val label = rememberLoaded(context, sel.app) { appName(context, sel.app, emptyMap()) }
                Text(stringResource(R.string.history_on_screen, label ?: sel.app), style = MaterialTheme.typography.bodyMedium)
            } else if (sel.charging) {
                Text(stringResource(R.string.status_charging), style = MaterialTheme.typography.bodyMedium, color = muted)
            }
        }
        // The events of the marker under the finger, each with its own time: a marker spans a few points.
        here?.events?.let { list ->
            list.take(SELECTED_EVENTS).forEach { e ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 1.dp)) {
                    EventMark(e.kind)
                    Spacer(Modifier.width(6.dp))
                    Text(eventLine(context, e, withDate), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (list.size > SELECTED_EVENTS) {
                Note(pluralStringResource(R.plurals.hev_more, list.size - SELECTED_EVENTS, list.size - SELECTED_EVENTS))
            }
        }
    } else {
        Text(stringResource(R.string.history_average), color = muted, style = MaterialTheme.typography.bodySmall)
        Text(slice.average?.let { format(it, m, settings) } ?: "–", style = MaterialTheme.typography.headlineLarge)
        Text(
            stringResource(R.string.history_peak, slice.peak?.let { format(it, m, settings) } ?: "–"),
            color = muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.heightIn(min = 28.dp),
        )
    }
    Spacer(Modifier.height(8.dp))
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(180.dp + laneDp)
            .onSizeChanged { widthPx = it.width }
            .semantics {
                contentDescription = overview
                if (pointText != null) stateDescription = pointText
                customActions = listOfNotNull(
                    CustomAccessibilityAction(previous) { onSelect(((selected ?: data.size) - 1).coerceAtLeast(0)); true },
                    CustomAccessibilityAction(next) { onSelect(((selected ?: -1) + 1).coerceAtMost(data.lastIndex)); true },
                    if (markers.isEmpty()) null else CustomAccessibilityAction(previousEvent) {
                        HistoryEvents.previous(markers, selected)?.let { onSelect(it); true } ?: false
                    },
                    if (markers.isEmpty()) null else CustomAccessibilityAction(nextEvent) {
                        HistoryEvents.next(markers, selected)?.let { onSelect(it); true } ?: false
                    },
                )
            }
            .pointerInput(slice) {
                detectTapGestures { o -> onSelect((o.x / size.width * data.lastIndex).roundToInt().coerceIn(0, data.lastIndex)) }
            }
            .pointerInput(slice) {
                // Horizontal only: the chart sits in a list that scrolls, and a swipe up that starts here must scroll it.
                detectHorizontalDragGestures { change, _ ->
                    onSelect((change.position.x / size.width * data.lastIndex).roundToInt().coerceIn(0, data.lastIndex))
                }
            }
    ) {
        val lane = laneDp.toPx()
        val plotH = size.height - lane
        val stepX = size.width / (data.size - 1)
        fun y(v: Double) = (plotH - ((v - lo) / (hi - lo)).coerceIn(0.0, 1.0) * plotH).toFloat()
        ticks.forEach { (v, _) -> drawLine(line, Offset(0f, y(v)), Offset(size.width, y(v)), strokeWidth = 1.dp.toPx()) }
        // Charging periods as a soft band, so a flat battery line reads as "plugged in".
        data.forEachIndexed { i, b ->
            if (b.charging) {
                val left = maxOf(0f, (i - 0.5f) * stepX)
                val right = minOf(size.width, (i + 0.5f) * stepX)
                drawRect(Metric.Energy.copy(alpha = 0.08f), Offset(left, 0f), androidx.compose.ui.geometry.Size(right - left, plotH))
            }
        }
        val path = Path()
        val fill = Path()
        var open = false
        var startX = 0f
        var lastX = 0f
        data.forEachIndexed { i, b ->
            val v = b.value
            val x = i * stepX
            if (v == null) {
                if (open) { fill.lineTo(lastX, plotH); fill.lineTo(startX, plotH); fill.close() }
                open = false
                return@forEachIndexed
            }
            if (!open) {
                path.moveTo(x, y(v)); fill.moveTo(x, plotH); fill.lineTo(x, y(v)); startX = x; open = true
            } else {
                path.lineTo(x, y(v)); fill.lineTo(x, y(v))
            }
            lastX = x
        }
        if (open) { fill.lineTo(lastX, plotH); fill.lineTo(startX, plotH); fill.close() }
        drawPath(fill, Brush.verticalGradient(listOf(stroke.copy(alpha = 0.28f), stroke.copy(alpha = 0f)), endY = plotH))
        drawPath(path, stroke, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        // A single minute between two gaps is still a reading. There is no line segment to draw.
        data.forEachIndexed { i, b ->
            if (b.value != null && data.getOrNull(i - 1)?.value == null && data.getOrNull(i + 1)?.value == null) {
                drawCircle(stroke, 2.5.dp.toPx(), Offset(i * stepX, y(b.value)))
            }
        }
        // The scale, on top of the curve's fill so it stays readable where the values are high.
        // Each on a little of the card's colour: a curve running through the digits made them unreadable.
        ticks.forEach { (v, text) ->
            val at = Offset(0f, y(v) - text.size.height - 1.dp.toPx())
            drawRoundRect(
                cardColor.copy(alpha = 0.8f), at, androidx.compose.ui.geometry.Size(text.size.width + 4.dp.toPx(), text.size.height.toFloat()),
                androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
            )
            drawText(text, topLeft = at)
        }
        selected?.let { i ->
            val x = i * stepX
            drawLine(muted, Offset(x, 0f), Offset(x, plotH), strokeWidth = 1.5f)
            data[i].value?.let {
                drawCircle(cardColor, 6.dp.toPx(), Offset(x, y(it)))
                drawCircle(stroke, 4.dp.toPx(), Offset(x, y(it)))
            }
        }
        // The markers: shape centred on the points they cover, the count beside it when more than one.
        val laneY = plotH + lane / 2
        markers.forEach { mk ->
            val label = if (mk.events.size > 1) measurer.measure(if (mk.events.size > 99) "99+" else mk.events.size.toString(), countStyle) else null
            val w = 2 * markR + (label?.let { 2.dp.toPx() + it.size.width } ?: 0f)
            val left = (mk.center.toFloat() * stepX - w / 2).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
            val c = Offset(left + markR, laneY)
            if (mk == here) drawCircle(muted, markR + 2.dp.toPx(), c, style = Stroke(width = 1.5f))
            drawEventMark(mk.kind, c, markR, kindColors.getValue(mk.kind))
            label?.let { drawText(it, topLeft = Offset(left + 2 * markR + 2.dp.toPx(), laneY - it.size.height / 2f)) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        val fmt = if (to - from > 2 * DAY) DateFormat.getDateInstance(DateFormat.SHORT) else DateFormat.getTimeInstance(DateFormat.SHORT)
        Text(fmt.format(Date(from)), color = muted, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.weight(1f))
        Text(fmt.format(Date(slice.span.last)), color = muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
    }
}

/** Events of the selected marker in the chart's header; the list below the chart has the rest. */
private const val SELECTED_EVENTS = 3
