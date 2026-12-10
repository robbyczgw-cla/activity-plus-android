package xyz.activityplus.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Interrupters
import xyz.activityplus.android.data.InterruptionReader
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.AppIcon
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.rememberLoaded
import xyz.activityplus.android.ui.theme.Metric

private const val TOP = 5

/**
 * "Who interrupts you", below the app list. [tally] is the list's own range (today or 7 days), counted in
 * the same pass over the usage events. Only an empty range needs the week around it, to tell a quiet day
 * from a phone that does not report these events.
 */
@Composable
fun InterruptersCard(tally: Interrupters.Tally, days: Int, labels: Map<String, String>) {
    val context = LocalContext.current
    val rows = remember(tally) { tally.total() }
    val needWeek = rows.isEmpty() && days < InterruptionReader.DAYS
    val loaded = rememberLoaded(tally, needWeek) {
        if (needWeek) InterruptionReader.week(context) ?: Interrupters.Tally.EMPTY else tally
    }
    val week = if (needWeek) loaded else tally
    InterruptersContent(access = true, rows = rows, week = week, days = days, labels = labels)
}

/** [week] is null while it loads. */
@Composable
internal fun InterruptersContent(
    access: Boolean,
    rows: List<Interrupters.Count>,
    week: Interrupters.Tally?,
    days: Int,
    labels: Map<String, String> = emptyMap(),
) {
    val context = LocalContext.current
    Card {
        CardHeader(
            stringResource(R.string.irq_title), Metric.Warn, Icons.Outlined.NotificationsActive,
            caption = stringResource(if (days == 1) R.string.range_today else R.string.range_7d),
        )
        Spacer(Modifier.height(4.dp))
        Note(stringResource(R.string.irq_caption))
        Spacer(Modifier.height(8.dp))
        if (!access) {
            Text(stringResource(R.string.irq_needs_access), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { Actions.usageAccess(context) }, modifier = Modifier.padding(top = 10.dp)) {
                Text(stringResource(R.string.access_button))
            }
            return@Card
        }
        if (week == null) {
            Note(stringResource(R.string.loading))
            return@Card
        }
        when (Interrupters.state(rows, week)) {
            Interrupters.State.SOME -> {
                rows.take(TOP).forEach { InterrupterRow(it, appName(context, it.pkg, labels)) }
                if (rows.size > TOP) Note(pluralStringResource(R.plurals.irq_more, rows.size - TOP, rows.size - TOP))
                Spacer(Modifier.height(6.dp))
                Note(stringResource(R.string.irq_screen_note, (Interrupters.SCREEN_ON_WINDOW_MS / 1000).toInt()))
            }
            Interrupters.State.NONE -> Text(
                stringResource(if (days == 1) R.string.irq_none_today else R.string.irq_none_7d),
                style = MaterialTheme.typography.bodyMedium,
            )
            Interrupters.State.NOT_REPORTED -> Text(
                pluralStringResource(R.plurals.irq_not_reported, week.usedDays, week.usedDays),
                style = MaterialTheme.typography.bodyMedium,
            )
            Interrupters.State.TOO_EARLY -> Text(stringResource(R.string.irq_too_early), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun InterrupterRow(c: Interrupters.Count, name: String) {
    val context = LocalContext.current
    val settingsFor = stringResource(R.string.irq_fix, name)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        AppIcon(c.pkg, 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (c.screenOn > 0) Note(pluralStringResource(R.plurals.irq_row_screen, c.screenOn, c.screenOn))
            // The visible label is short; a screen reader hears which app's settings it opens.
            TextButton(
                onClick = { Actions.notificationSettings(context, c.pkg) },
                // A little side padding: with none, a label that wraps at large text loses its first letter.
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                modifier = Modifier.semantics { contentDescription = settingsFor },
            ) { Text(stringResource(R.string.irq_settings), textAlign = TextAlign.Start) }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            pluralStringResource(R.plurals.irq_times, c.times, c.times),
            style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
        )
    }
}
