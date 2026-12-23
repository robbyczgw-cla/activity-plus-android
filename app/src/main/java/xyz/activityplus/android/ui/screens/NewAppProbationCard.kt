package xyz.activityplus.android.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.NewAppProbation
import xyz.activityplus.android.data.ProbationLoader
import xyz.activityplus.android.ui.AppIcon
import xyz.activityplus.android.ui.components.Badge
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.tapRow
import xyz.activityplus.android.ui.rememberLoaded
import xyz.activityplus.android.ui.rememberResumes
import xyz.activityplus.android.ui.theme.Metric
import xyz.activityplus.android.ui.theme.forText
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val MAX_SHOWN = 5

/**
 * 72-hour check-in card for recently installed user apps on the Apps screen. Renders nothing when
 * there are no active new-app entries, so the screen stays quiet when nothing was installed lately.
 */
@Composable
fun NewAppProbationCard(onOpenApp: (String) -> Unit, onPro: () -> Unit) {
    val context = LocalContext.current
    val revision by ProbationLoader.changed.collectAsState()
    val resumes = rememberResumes()
    val loaded = rememberLoaded(refresh = revision to resumes) { ProbationLoader.load(context) } ?: return
    if (loaded.entries.isEmpty()) return
    NewAppProbationContent(
        entries = loaded.entries,
        hasProGrant = loaded.hasProGrant,
        onOpenApp = onOpenApp,
        onDismiss = { entry -> ProbationLoader.dismiss(context, entry.pkg, entry.installedMillis) },
        onPro = onPro,
    )
}

@Composable
internal fun NewAppProbationContent(
    entries: List<NewAppProbation.Entry>,
    hasProGrant: Boolean,
    onOpenApp: (String) -> Unit,
    onDismiss: (NewAppProbation.Entry) -> Unit,
    onPro: () -> Unit,
) {
    if (entries.isEmpty()) return
    Card {
        CardHeader(
            title = stringResource(R.string.prob_title),
            color = Metric.Cpu,
            icon = Icons.Outlined.Schedule,
        )
        Spacer(Modifier.height(4.dp))
        Note(stringResource(R.string.prob_caption))
        Spacer(Modifier.height(8.dp))
        entries.take(MAX_SHOWN).forEach { entry ->
            ProbationRow(
                entry = entry,
                onOpen = { onOpenApp(entry.pkg) },
                onDismiss = { onDismiss(entry) },
            )
        }
        if (entries.size > MAX_SHOWN) {
            Spacer(Modifier.height(4.dp))
            Note(pluralStringResource(R.plurals.prob_more, entries.size - MAX_SHOWN, entries.size - MAX_SHOWN))
        }
        if (!hasProGrant) {
            Spacer(Modifier.height(8.dp))
            Note(stringResource(R.string.prob_pro_note))
            TextButton(
                onClick = onPro,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.prob_pro_action))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProbationRow(
    entry: NewAppProbation.Entry,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .tapRow(stringResource(R.string.a11y_open_details), onOpen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(entry.pkg, 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ProbationBadge(entry)
                }
                Spacer(Modifier.height(2.dp))
                ProbationSummary(entry)
            }
        }
        if (entry.status != NewAppProbation.Status.WATCHING) {
            val doneA11y = stringResource(R.string.prob_done_a11y, entry.label)
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                modifier = Modifier
                    .padding(start = 48.dp)
                    .semantics { contentDescription = doneA11y },
            ) {
                Text(stringResource(R.string.prob_done))
            }
        }
    }
}

@Composable
private fun ProbationBadge(entry: NewAppProbation.Entry) {
    when (entry.status) {
        NewAppProbation.Status.READY_NOTABLE -> Badge(stringResource(R.string.prob_badge_checkin), Metric.Warn)
        NewAppProbation.Status.READY_QUIET -> Badge(stringResource(R.string.prob_badge_quiet), Metric.Energy)
        NewAppProbation.Status.READY_UNMEASURED -> Badge(stringResource(R.string.prob_badge_unmeasured), Metric.Cpu)
        NewAppProbation.Status.WATCHING -> Badge(
            stringResource(R.string.prob_badge_day, NewAppProbation.dayOfProbation(entry.hoursInstalled)),
            Metric.Cpu,
        )
    }
}

@Composable
private fun ProbationSummary(entry: NewAppProbation.Entry) {
    when (entry.status) {
        NewAppProbation.Status.READY_NOTABLE -> {
            val context = LocalContext.current
            val parts = entry.flags.map { probationFlagText(context, it) }
            Text(
                parts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = Metric.Warn.forText(),
            )
        }
        NewAppProbation.Status.READY_QUIET -> {
            // Says what was looked at: without the Pro setup "quiet" only covers data, notifications and crashes.
            val checked = entry.measured.sorted().map { stringResource(signalRes(it)) }
            Note(stringResource(R.string.prob_quiet_summary) + if (checked.isEmpty()) "" else " " + stringResource(R.string.prob_checked, checked.joinToString(", ")))
        }
        NewAppProbation.Status.READY_UNMEASURED -> Note(stringResource(R.string.prob_unmeasured_summary))
        NewAppProbation.Status.WATCHING -> Note(stringResource(R.string.prob_watching_summary))
    }
}

private fun signalRes(s: NewAppProbation.Signal): Int = when (s) {
    NewAppProbation.Signal.WAKEUPS -> R.string.prob_sig_wakeups
    NewAppProbation.Signal.BATTERY -> R.string.prob_sig_battery
    NewAppProbation.Signal.SENSORS -> R.string.prob_sig_sensors
    NewAppProbation.Signal.CRASHES -> R.string.prob_sig_crashes
    NewAppProbation.Signal.NOTIFICATIONS -> R.string.prob_sig_notifications
    NewAppProbation.Signal.DATA -> R.string.prob_sig_data
}

/** One measured fact about a new app, for the card and the notification. */
internal fun probationFlagText(context: Context, flag: NewAppProbation.Flag): String {
    val n = flag.value.roundToInt()
    fun count(id: Int) = context.resources.getQuantityString(id, n, n)
    return when (flag.kind) {
        NewAppProbation.FlagKind.HIGH_WAKEUPS -> count(R.plurals.prob_flag_wakeups)
        NewAppProbation.FlagKind.LONG_WAKELOCKS -> context.getString(R.string.prob_flag_wakelock, Format.duration((flag.value * 60.0).roundToLong()))
        NewAppProbation.FlagKind.HEAVY_BG_BATTERY -> context.getString(R.string.prob_flag_battery, Format.number(flag.value, 0))
        NewAppProbation.FlagKind.BG_SENSOR -> count(R.plurals.prob_flag_sensor)
        NewAppProbation.FlagKind.CRASHES -> count(R.plurals.prob_flag_crashes)
        NewAppProbation.FlagKind.NOISY_NOTIFICATIONS -> count(R.plurals.prob_flag_notifications)
        NewAppProbation.FlagKind.HEAVY_BG_DATA -> context.getString(R.string.prob_flag_data, Format.bytes(flag.value.roundToLong()).toString())
    }
}
