package xyz.activityplus.android.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.OsUpdate
import xyz.activityplus.android.data.OsUpdateLoader
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.UpdateText
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.StatLine
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.theme.Metric

/*
 * "Since the OS update" (core/OsUpdate): shows the most recent Android version, security patch,
 * system build, or Google Play system update and compares daily battery, sleep, and heat medians
 * before vs. after. Honest wording throughout ("since", never "because"), with a settling note
 * during the first 3 days after an update.
 */

@Composable
fun OsUpdateCard() {
    val context = LocalContext.current
    val result = rememberLoadedResult(Unit) { OsUpdateLoader.load(context) }
    when (result) {
        is Loaded.Value -> OsUpdateContent(result.value)
        Loaded.Loading -> OsUpdateContent(null)
        Loaded.Failed -> UnreadCard(result, stringResource(R.string.osu_title), Metric.Cpu, Icons.Outlined.SystemUpdate)
    }
}

/** Testable inner content: [loaded] is null while loading off the main thread. */
@Composable
internal fun OsUpdateContent(loaded: OsUpdateLoader.Loaded?) {
    val context = LocalContext.current
    if (loaded == null) {
        Card {
            CardHeader(stringResource(R.string.osu_title), Metric.Cpu, Icons.Outlined.SystemUpdate)
            Spacer(Modifier.height(8.dp))
            Note(stringResource(R.string.loading))
        }
        return
    }

    val verdict = loaded.verdict
    if (verdict == null) {
        val current = loaded.current
        val caption = current.release.takeIf { it.isNotBlank() }?.let { stringResource(R.string.osu_android, it) }
        Card {
            CardHeader(stringResource(R.string.osu_title), Metric.Cpu, Icons.Outlined.SystemUpdate, caption)
            Spacer(Modifier.height(6.dp))
            val summary = when {
                current.release.isNotBlank() && current.securityPatch.isNotBlank() ->
                    stringResource(R.string.osu_current_version_patch, current.release, current.securityPatch)
                current.release.isNotBlank() ->
                    stringResource(R.string.osu_android, current.release)
                current.securityPatch.isNotBlank() ->
                    current.securityPatch
                else -> null
            }
            if (summary != null) {
                StatLine(stringResource(R.string.osu_current_label), summary)
                Spacer(Modifier.height(4.dp))
            }
            Note(stringResource(R.string.osu_watching))
        }
        return
    }

    val headerColor = when (verdict) {
        is OsUpdate.Verdict.Compared -> when {
            verdict.deltas.any { it.worse } -> Metric.Warn
            verdict.deltas.isNotEmpty() -> Metric.Energy
            else -> Metric.Cpu
        }
        is OsUpdate.Verdict.Settling, is OsUpdate.Verdict.TooLittleBefore -> Metric.Cpu
    }
    val date = UpdateText.date(context, verdict.event.timeMillis)
    val title = eventTitle(context, verdict.event)

    Card {
        CardHeader(stringResource(R.string.osu_title), headerColor, Icons.Outlined.SystemUpdate, date)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))

        when (verdict) {
            is OsUpdate.Verdict.Settling -> {
                Note(stringResource(R.string.osu_settling))
            }
            is OsUpdate.Verdict.TooLittleBefore -> {
                Note(stringResource(R.string.osu_too_little_before, verdict.beforeDays))
            }
            is OsUpdate.Verdict.Compared -> {
                Note(stringResource(R.string.osu_days_compared, verdict.beforeDays, verdict.afterDays))
                Spacer(Modifier.height(6.dp))
                if (verdict.deltas.isEmpty()) {
                    Text(stringResource(R.string.osu_no_change), style = MaterialTheme.typography.bodyMedium)
                } else {
                    for (delta in verdict.deltas) {
                        StatLine(
                            label = metricLabel(context, delta.metric),
                            value = "${formatMetric(context, delta.metric, delta.before)} → ${formatMetric(context, delta.metric, delta.after)}",
                            valueColor = if (delta.worse) Metric.Warn else Metric.Energy,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Note(stringResource(R.string.osu_note))
            }
        }
    }
}

private fun eventTitle(context: Context, event: OsUpdate.Event): String = when (event.kind) {
    OsUpdate.Kind.ANDROID_VERSION ->
        if (!event.oldValue.isNullOrBlank()) context.getString(R.string.osu_kind_android_from, event.oldValue, event.newValue)
        else context.getString(R.string.osu_kind_android, event.newValue)
    OsUpdate.Kind.SECURITY_PATCH -> context.getString(R.string.osu_kind_patch, event.newValue)
    OsUpdate.Kind.SYSTEM_BUILD -> context.getString(R.string.osu_kind_build, event.newValue)
    OsUpdate.Kind.PLAY_SYSTEM -> context.getString(R.string.osu_kind_play)
}

private fun metricLabel(context: Context, metric: OsUpdate.Metric): String = when (metric) {
    OsUpdate.Metric.SCREEN_POWER -> context.getString(R.string.osu_metric_screen_power)
    OsUpdate.Metric.SCREEN_OFF_DRAIN -> context.getString(R.string.osu_metric_screen_off)
    OsUpdate.Metric.NIGHT_DRAIN -> context.getString(R.string.osu_metric_night_drain)
    OsUpdate.Metric.NIGHT_DEEP_SLEEP -> context.getString(R.string.osu_metric_night_deep)
    OsUpdate.Metric.HEAT_THROTTLE -> context.getString(R.string.osu_metric_heat)
}

private fun formatMetric(context: Context, metric: OsUpdate.Metric, value: Double): String = when (metric) {
    OsUpdate.Metric.SCREEN_POWER -> Format.watts(value).toString()
    OsUpdate.Metric.SCREEN_OFF_DRAIN, OsUpdate.Metric.NIGHT_DRAIN -> "${Format.number(value, 1)} %/h"
    OsUpdate.Metric.NIGHT_DEEP_SLEEP -> Format.percent(value)
    OsUpdate.Metric.HEAT_THROTTLE -> context.getString(R.string.osu_min_per_day, Format.number(value, 0))
}
