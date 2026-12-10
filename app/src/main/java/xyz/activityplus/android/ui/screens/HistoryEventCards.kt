package xyz.activityplus.android.ui.screens

import android.content.Context
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.HistoryEvents
import xyz.activityplus.android.core.HistoryEvents.Event
import xyz.activityplus.android.core.HistoryEvents.Kind
import xyz.activityplus.android.core.OsUpdate
import xyz.activityplus.android.data.ActionLog
import xyz.activityplus.android.data.ExitStore
import xyz.activityplus.android.data.OsUpdateStore
import xyz.activityplus.android.data.ThermalStore
import xyz.activityplus.android.data.UpdateLog
import xyz.activityplus.android.service.ExitLogSampler
import xyz.activityplus.android.ui.AppIcon
import xyz.activityplus.android.ui.UpdateText
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.tapRow
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.Metric
import xyz.activityplus.android.ui.theme.forGraphic

/** Whether crashes could be read: Android 11 keeps exit records, and only the computer grant reads them. */
enum class CrashAccess { OK, NO_GRANT, UNSUPPORTED }

data class HistoryEventData(val events: List<Event>, val crashes: CrashAccess)

/**
 * The events of [from]..[to], one query per store. Files that were never written are not opened
 * (that would create them). Runs on the screen's loader, off the main thread.
 */
fun loadHistoryEvents(context: Context, from: Long, to: Long): HistoryEventData {
    val crashes = when {
        Build.VERSION.SDK_INT < 30 -> CrashAccess.UNSUPPORTED
        !ExitLogSampler.hasGrant(context) -> CrashAccess.NO_GRANT
        else -> CrashAccess.OK
    }
    val updates = UpdateLog.ifExists(context)?.events(from).orEmpty()
    val osUpdates = OsUpdateStore.ifExists(context)?.between(from, to).orEmpty()
    val thermal = ThermalStore.ifExists(context)?.events(from).orEmpty()
    // Rows written before the grant was taken back are still true, so they are shown when present.
    val exits = if (crashes != CrashAccess.UNSUPPORTED && ExitStore.exists(context)) ExitStore.get(context).between(from, to) else emptyList()
    val actions = if (ActionLog.exists(context)) ActionLog.get(context).between(from, to).map { HistoryEvents.Action(it.time, it.pkg, it.kind) } else emptyList()
    return HistoryEventData(HistoryEvents.collect(from, to, updates, thermal, exits, actions, osUpdates), crashes)
}

/** How many rows the list shows before "and N more"; the chart's markers hold the rest. */
private const val LIST_ROWS = 8

/**
 * "Events in this range", newest first. [chartFrom] is where the chart's curve starts, null when
 * there is no chart yet; rows before it have no point to select. [onSelect] selects a row's point.
 */
@Composable
fun HistoryEventsCard(
    data: HistoryEventData?,
    chartFrom: Long?,
    withDate: Boolean,
    onSelect: (Event) -> Unit,
    onPro: () -> Unit,
) {
    val context = LocalContext.current
    Card {
        CardHeader(stringResource(R.string.hev_title), Metric.Cpu)
        Spacer(Modifier.height(8.dp))
        if (data == null) {
            Note(stringResource(R.string.loading))
            return@Card
        }
        val events = data.events
        if (events.isEmpty()) {
            Note(stringResource(R.string.hev_none))
        } else {
            if (chartFrom == null) {
                Note(stringResource(R.string.hev_no_chart))
            } else if (events.first().time < chartFrom) {
                Note(stringResource(R.string.hev_before_chart, eventTime(context, chartFrom, true)))
            }
            EventLegend(events.map { it.kind }.toSet())
            Spacer(Modifier.height(4.dp))
            events.asReversed().take(LIST_ROWS).forEach { e ->
                val onChart = chartFrom != null && e.time >= chartFrom
                EventRow(e, withDate, if (onChart) ({ onSelect(e) }) else null)
            }
            if (events.size > LIST_ROWS) {
                Note(pluralStringResource(R.plurals.hev_more, events.size - LIST_ROWS, events.size - LIST_ROWS))
            }
        }
        when (data.crashes) {
            CrashAccess.OK -> Unit
            CrashAccess.UNSUPPORTED -> Note(stringResource(R.string.hev_crash_old), Modifier.padding(top = 8.dp))
            CrashAccess.NO_GRANT -> {
                Note(stringResource(R.string.hev_crash_grant), Modifier.padding(top = 8.dp))
                TextButton(onClick = onPro) { Text(stringResource(R.string.exits_pro)) }
            }
        }
    }
}

@Composable
private fun EventRow(e: Event, withDate: Boolean, onClick: (() -> Unit)?) {
    val context = LocalContext.current
    val time = eventTime(context, e.time, withDate)
    val sentence = eventSentence(context, e)
    val base = if (onClick != null) Modifier.tapRow(stringResource(R.string.hev_show), onClick) else Modifier
    Row(
        base.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EventMark(e.kind)
        Spacer(Modifier.width(8.dp))
        val pkg = e.pkg
        if (pkg != null) {
            AppIcon(pkg, 24.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(time, style = MaterialTheme.typography.bodySmall, color = LocalSurfaces.current.muted)
            Text(sentence, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Which shape stands for what, for the kinds in the range only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventLegend(kinds: Set<Kind>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Kind.entries.filter { it in kinds }.forEach { k ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                EventMark(k)
                Spacer(Modifier.width(4.dp))
                Text(kindLabel(k), style = MaterialTheme.typography.labelSmall, color = LocalSurfaces.current.muted)
            }
        }
    }
}

@Composable
private fun kindLabel(k: Kind) = stringResource(
    when (k) {
        Kind.CRASH -> R.string.hev_kind_crash
        Kind.HEAT -> R.string.hev_kind_heat
        Kind.UPDATE -> R.string.hev_kind_update
        Kind.ACTION -> R.string.hev_kind_action
    }
)

/** The shape of [kind] as a small picture; the text next to it says what it is, so TalkBack skips it. */
@Composable
fun EventMark(kind: Kind) {
    val color = kindColor(kind)
    Canvas(Modifier.size(12.dp).clearAndSetSemantics {}) { drawEventMark(kind, center, size.minDimension / 2, color) }
}

@Composable
fun kindColor(kind: Kind): Color = when (kind) {
    Kind.CRASH -> Metric.Heat
    Kind.HEAT -> Metric.Warn
    Kind.UPDATE -> Metric.Cpu
    Kind.ACTION -> Metric.Energy
}.forGraphic()

/**
 * Colour and shape, so the kinds differ without colour too: a square for a crash, a diamond for heat,
 * a triangle (an arrow up) for an update and a circle for the user's own change.
 */
fun DrawScope.drawEventMark(kind: Kind, c: Offset, r: Float, color: Color) {
    when (kind) {
        Kind.CRASH -> drawRect(color, Offset(c.x - r * 0.85f, c.y - r * 0.85f), Size(r * 1.7f, r * 1.7f))
        Kind.HEAT -> drawPath(Path().apply {
            moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close()
        }, color)
        Kind.UPDATE -> drawPath(Path().apply {
            moveTo(c.x, c.y - r); lineTo(c.x + r, c.y + r * 0.8f); lineTo(c.x - r, c.y + r * 0.8f); close()
        }, color)
        Kind.ACTION -> drawCircle(color, r * 0.9f, c)
    }
}

fun eventTime(context: Context, millis: Long, withDate: Boolean): String = DateUtils.formatDateTime(
    context, millis,
    DateUtils.FORMAT_SHOW_TIME or (if (withDate) DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH else 0),
)

/** One plain sentence with the app's name: what Activity+ knows happened, nothing it guesses. */
fun eventSentence(context: Context, e: Event): String {
    val app = e.pkg?.let { appName(context, it, emptyMap()) }
    return when (e) {
        is HistoryEvents.Update -> UpdateText.version(e.versionName)
            ?.let { context.getString(R.string.hev_update, app, it) } ?: context.getString(R.string.hev_update_nov, app)
        is HistoryEvents.SystemUpdate -> when (e.update.kind) {
            OsUpdate.Kind.ANDROID_VERSION -> if (e.update.oldValue != null) {
                context.getString(R.string.osu_kind_android_from, e.update.oldValue, e.update.newValue)
            } else {
                context.getString(R.string.osu_kind_android, e.update.newValue)
            }
            OsUpdate.Kind.SECURITY_PATCH -> context.getString(R.string.osu_kind_patch, e.update.newValue)
            OsUpdate.Kind.SYSTEM_BUILD -> context.getString(R.string.osu_kind_build, e.update.newValue)
            OsUpdate.Kind.PLAY_SYSTEM -> context.getString(R.string.osu_kind_play)
        }
        is HistoryEvents.Heat -> {
            val duration = Format.duration(e.durationMillis / 1000)
            when {
                e.ongoing && app != null -> context.getString(R.string.hev_heat_ongoing_app, duration, app)
                e.ongoing -> context.getString(R.string.hev_heat_ongoing, duration)
                app != null -> context.getString(R.string.hev_heat_app, duration, app)
                else -> context.getString(R.string.hev_heat, duration)
            }
        }
        is HistoryEvents.Crash -> context.getString(
            when (e.reason) {
                6 -> R.string.hev_anr
                7 -> R.string.hev_start_failed
                9 -> R.string.hev_excessive
                else -> R.string.hev_crash
            },
            app,
        )
        is HistoryEvents.Action ->
            if (app != null) context.getString(R.string.hev_action, app) else context.getString(R.string.hev_action_phone)
    }
}

/** "18:10 · WhatsApp updated to v2.24", for the chart's header and TalkBack. */
fun eventLine(context: Context, e: Event, withDate: Boolean) = eventTime(context, e.time, withDate) + " · " + eventSentence(context, e)
