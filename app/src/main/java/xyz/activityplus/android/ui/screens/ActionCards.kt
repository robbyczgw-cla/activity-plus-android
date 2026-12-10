package xyz.activityplus.android.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.ActionEffect
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.data.ActionLoader
import xyz.activityplus.android.data.ActionLog
import xyz.activityplus.android.pro.ProShell
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.rememberLoaded

@Composable
fun TrackActionButton(pkg: String, kind: String) {
    val context = LocalContext.current
    val metrics = ActionEffect.metrics(kind, hasProMeasurements(context))
    if (metrics.isEmpty()) return
    val revision by ActionLog.changed.collectAsState()
    // From the log, not from memory: reopening the page must not offer the same action a second time.
    val tracking = rememberLoaded(pkg, kind, revision) { ActionLog.exists(context) && ActionLog.get(context).isTracking(pkg, kind) } ?: return
    if (tracking) {
        Note(stringResource(R.string.effect_tracking))
    } else {
        TextButton(onClick = { ActionLog.get(context).add(pkg, kind, metrics.map { it.name }) }) {
            Text(stringResource(R.string.effect_did_it))
        }
    }
}

fun hasProMeasurements(context: Context): Boolean =
    with(ProShell) { access(context).ready }

@Composable
private fun rememberActions(): List<ActionLoader.Comparison>? {
    val context = LocalContext.current
    val revision by ActionLog.changed.collectAsState()
    return rememberLoaded(refresh = revision) { ActionLoader.load(context) }
}

@Composable
fun ActionEffectsCard() {
    val context = LocalContext.current
    val actions = rememberActions() ?: return
    if (actions.isEmpty()) return
    Card {
        Text(stringResource(R.string.effect_title), style = MaterialTheme.typography.titleMedium)
        Note(stringResource(R.string.effect_explain))
        actions.forEach { comparison ->
            Spacer(Modifier.height(8.dp))
            Text(comparison.action.pkg?.let { appName(context, it, emptyMap()) } ?: stringResource(R.string.effect_phone), style = MaterialTheme.typography.titleSmall)
            comparison.results.forEach { (metric, result) ->
                Text(effectLine(metric, result), style = MaterialTheme.typography.bodyMedium)
            }
            if (comparison.updated) Note(stringResource(R.string.effect_updated))
            TextButton(onClick = { ActionLog.get(context).remove(comparison.action.id) }) { Text(stringResource(R.string.effect_stop)) }
        }
        Note(stringResource(R.string.effect_cause))
    }
}

@Composable
fun AppActionEffect(pkg: String) {
    val comparison = rememberActions()?.firstOrNull { it.action.pkg == pkg } ?: return
    val first = comparison.results.entries.firstOrNull { it.value is ActionEffect.Result.Compared } ?: comparison.results.entries.firstOrNull() ?: return
    Note(stringResource(R.string.effect_title) + ": " + effectLine(first.key, first.value))
}

@Composable
private fun effectLine(metric: ActionEffect.Metric, result: ActionEffect.Result): String {
    val label = stringResource(when (metric) {
        ActionEffect.Metric.BACKGROUND -> R.string.effect_background
        ActionEffect.Metric.WAKEUPS -> R.string.effect_wakeups
        ActionEffect.Metric.WAKELOCK -> R.string.effect_wakelock
        ActionEffect.Metric.MOBILE -> R.string.effect_mobile
        ActionEffect.Metric.WIFI -> R.string.effect_wifi
        ActionEffect.Metric.DRAIN -> R.string.effect_drain
        ActionEffect.Metric.DEEP_SLEEP -> R.string.effect_sleep
    })
    val perDay = stringResource(R.string.effect_per_day, "%s")
    fun value(v: Double): String = when (metric) {
        ActionEffect.Metric.BACKGROUND -> perDay.format(Format.number(v, 1) + " mAh")
        ActionEffect.Metric.WAKEUPS -> perDay.format(Format.number(v, 0))
        ActionEffect.Metric.WAKELOCK -> perDay.format(Format.duration((v / 1000).toLong()))
        ActionEffect.Metric.MOBILE, ActionEffect.Metric.WIFI -> perDay.format(Format.bytes(v.toLong()).toString())
        ActionEffect.Metric.DRAIN -> Format.number(v, 1) + " %/h"
        ActionEffect.Metric.DEEP_SLEEP -> Format.number(v * 100, 0) + " %"
    }
    return when (result) {
        is ActionEffect.Result.Waiting -> label + ": " + stringResource(if (result.daysAfter < 3) R.string.effect_wait_days else if (result.missingBefore) R.string.effect_wait_before else R.string.effect_wait_after)
        is ActionEffect.Result.Compared -> label + ": " + stringResource(when (result.outcome) {
            ActionEffect.Outcome.BETTER -> R.string.effect_better
            ActionEffect.Outcome.NO_CHANGE -> R.string.effect_same
            ActionEffect.Outcome.WORSE -> R.string.effect_worse
        }, value(result.before), value(result.after))
    }
}
