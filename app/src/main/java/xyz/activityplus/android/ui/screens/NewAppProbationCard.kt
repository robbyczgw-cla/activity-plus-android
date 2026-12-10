package xyz.activityplus.android.ui.screens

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
            val parts = entry.flags.map { flagText(it) }
            Text(
                parts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = Metric.Warn.forText(),
            )
        }
        NewAppProbation.Status.READY_QUIET -> Note(stringResource(R.string.prob_quiet_summary))
        NewAppProbation.Status.WATCHING -> Note(stringResource(R.string.prob_watching_summary))
    }
}

@Composable
private fun flagText(flag: NewAppProbation.Flag): String = when (flag.kind) {
    NewAppProbation.FlagKind.HIGH_WAKEUPS -> {
        val n = flag.value.roundToInt()
        pluralStringResource(R.plurals.prob_flag_wakeups, n, n)
    }
    NewAppProbation.FlagKind.LONG_WAKELOCKS -> {
        stringResource(R.string.prob_flag_wakelock, Format.duration((flag.value * 60.0).roundToLong()))
    }
    NewAppProbation.FlagKind.HEAVY_BG_BATTERY -> {
        stringResource(R.string.prob_flag_battery, Format.number(flag.value, 0))
    }
    NewAppProbation.FlagKind.BG_SENSOR -> {
        val n = flag.value.roundToInt()
        pluralStringResource(R.plurals.prob_flag_sensor, n, n)
    }
    NewAppProbation.FlagKind.CRASHES -> {
        val n = flag.value.roundToInt()
        pluralStringResource(R.plurals.prob_flag_crashes, n, n)
    }
    NewAppProbation.FlagKind.NOISY_NOTIFICATIONS -> {
        val n = flag.value.roundToInt()
        pluralStringResource(R.plurals.prob_flag_notifications, n, n)
    }
    NewAppProbation.FlagKind.HEAVY_BG_DATA -> {
        stringResource(R.string.prob_flag_data, Format.bytes(flag.value.roundToLong()).toString())
    }
}
