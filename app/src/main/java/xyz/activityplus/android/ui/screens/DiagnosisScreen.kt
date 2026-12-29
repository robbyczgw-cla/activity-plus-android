package xyz.activityplus.android.ui.screens

import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ErrorOutline
import xyz.activityplus.android.ui.components.IconTile
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import xyz.activityplus.android.Tab
import xyz.activityplus.android.core.ActionEffect
import xyz.activityplus.android.core.Diagnosis
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.FindingText
import xyz.activityplus.android.ui.app
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.rememberLive
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.rememberSettings
import xyz.activityplus.android.ui.rememberUsageAccess
import xyz.activityplus.android.ui.theme.Metric

@Composable
fun DiagnosisScreen(onOpen: (Tab) -> Unit = {}) {
    val context = LocalContext.current
    val settings = rememberSettings()
    val access = rememberUsageAccess()
    var run by remember { mutableIntStateOf(0) }
    // The check waits for the first live sample, then uses today's per-app data.
    val ready = rememberLive().first != null
    val loaded = rememberLoadedResult(access, run, ready) {
        if (!ready) return@rememberLoadedResult null
        val data = loadApps(1, withStorage = true)
        val snapshot = app.monitor.latest.value ?: return@rememberLoadedResult null
        loadSchedule(context) // fresh alarms for the Doze alarm finding; the grant only, never Shizuku
        diagnose(
            context, snapshot, data, loadWakeLimit(context), sinceUpdate = loadSinceUpdate(context),
            throttlers = loadThrottlers(context, data.labels), backgroundLocation = loadBackgroundLocation(context),
            repeated = loadRepeatedExits(context, snapshot.timeMillis),
        )
    }
    val result = loaded.valueOrNull

    Screen(
        title = stringResource(R.string.diag_title),
        subtitle = stringResource(R.string.diag_subtitle),
        action = {
            IconButton(onClick = { run++ }) { Icon(Icons.Outlined.Refresh, stringResource(R.string.diag_again)) }
        },
    ) {
        if (!access) item { UsageAccessCard() }
        when {
            result == null -> item { LoadNote(loaded, loading = R.string.diag_checking) }
            result.isEmpty() -> item {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Outlined.CheckCircle, Metric.Energy)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.diag_fine_title), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Note(stringResource(R.string.diag_fine_body))
                }
            }
            else -> items(result) { f ->
                val t = FindingText.of(context, f, settings.fahrenheit)
                Card {
                    Row(verticalAlignment = Alignment.Top) {
                        // Icon and colour say how serious it is; a screen reader gets the word.
                        val severity = stringResource(
                            when (f.severity) {
                                Diagnosis.Severity.BAD -> R.string.a11y_severity_bad
                                Diagnosis.Severity.WARN -> R.string.a11y_severity_warn
                                Diagnosis.Severity.INFO -> R.string.a11y_severity_info
                            }
                        )
                        Box(Modifier.semantics { contentDescription = severity }) {
                            when (f.severity) {
                                Diagnosis.Severity.BAD -> IconTile(Icons.Outlined.ErrorOutline, Metric.Heat)
                                Diagnosis.Severity.WARN -> IconTile(Icons.Outlined.WarningAmber, Metric.Warn)
                                Diagnosis.Severity.INFO -> IconTile(Icons.Outlined.Info, Metric.Cpu)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(t.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(t.body, style = MaterialTheme.typography.bodyMedium)
                            if (t.action != null) {
                                FilledTonalButton(onClick = { Actions.open(context, f.fix, f.pkg) }, modifier = Modifier.padding(top = 10.dp)) {
                                    Text(t.action)
                                }
                            }
                            if (t.action != null && offersTracking(f, hasProMeasurements(context))) {
                                TrackActionButton(f.pkg!!, f.kind.name)
                            }
                            // The sensor log shows when and how often, which the app info page cannot.
                            if (f.kind == Diagnosis.Kind.BACKGROUND_LOCATION) {
                                TextButton(onClick = { onOpen(Tab.SENSORS) }) { Text(stringResource(R.string.sl_open_log) + " ›") }
                            }
                        }
                    }
                }
            }
        }
        // Only when a finding really has the button this line talks about.
        if (result.orEmpty().any { offersTracking(it, hasProMeasurements(context)) }) item { Note(stringResource(R.string.effect_diagnosis)) }
        item { Note(stringResource(R.string.diag_note), Modifier.padding(horizontal = 4.dp)) }
    }
}

private fun offersTracking(f: Diagnosis.Finding, pro: Boolean): Boolean =
    f.pkg != null && (f.fix == Diagnosis.Fix.APP_INFO || f.fix == Diagnosis.Fix.BATTERY_USAGE) && ActionEffect.metrics(f.kind.name, pro).isNotEmpty()
