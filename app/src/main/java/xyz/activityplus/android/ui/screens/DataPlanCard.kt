package xyz.activityplus.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import xyz.activityplus.android.R
import xyz.activityplus.android.core.DataPlan
import xyz.activityplus.android.core.DataPlanReader
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.data.Settings
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.app
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.rememberResumes
import xyz.activityplus.android.ui.rememberSettings

@Composable
fun DataPlanSettings(settings: Settings) {
    Card { DataPlanFields(settings) }
}

/** Setup right where the card is: the section in Settings is many screens down from the top. */
@Composable
fun DataPlanDialog(settings: Settings, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dp_title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { DataPlanFields(settings) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
}

@Composable
private fun DataPlanFields(settings: Settings) {
    Column {
        Toggle(stringResource(R.string.dp_enable), null, settings.dataPlanEnabled) { enabled -> app.prefs.update { it.copy(dataPlanEnabled = enabled) } }
        if (settings.dataPlanEnabled) {
            NumberField(stringResource(R.string.dp_limit), settings.dataPlanGb.toString(), true) { value ->
                value.toFloatOrNull()?.takeIf { it.isFinite() && it in 0.01f..10000f }?.let { n -> app.prefs.update { it.copy(dataPlanGb = n) } }
            }
            NumberField(stringResource(R.string.dp_day), settings.dataPlanDay.toString(), false) { value ->
                value.toIntOrNull()?.takeIf { it in 1..31 }?.let { n -> app.prefs.update { it.copy(dataPlanDay = n) } }
            }
            NumberField(stringResource(R.string.dp_warn), settings.dataPlanWarn.toString(), false) { value ->
                value.toIntOrNull()?.takeIf { it in 1..100 }?.let { n -> app.prefs.update { it.copy(dataPlanWarn = n) } }
            }
            Note(stringResource(R.string.dp_input_hint))
        }
    }
}

@Composable
private fun NumberField(label: String, initial: String, decimal: Boolean, onValue: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    OutlinedTextField(value = value, onValueChange = { value = it; onValue(it.replace(',', '.')) }, label = { Text(label) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
}

@Composable
fun DataPlanCard(access: Boolean, onSettings: () -> Unit) {
    val context = LocalContext.current
    val settings = rememberSettings()
    val resumes = rememberResumes()
    val now = DataPlan.now()
    val cycle = DataPlan.cycle(now, settings.dataPlanDay)
    val result = rememberLoadedResult(settings.dataPlanEnabled, access, settings.dataPlanDay, resumes) {
        val reader = DataPlanReader(context)
        if (reader.noSim()) Pair(true, null) else Pair(false, if (access && settings.dataPlanEnabled)
            reader.read(cycle.start.toInstant().toEpochMilli(), now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli(), now.toInstant().toEpochMilli()) else null)
    }
    Card {
        Text(stringResource(R.string.dp_title), style = MaterialTheme.typography.titleMedium)
        when {
            !settings.dataPlanEnabled -> {
                Note(stringResource(R.string.dp_setup))
                TextButton(onClick = onSettings) { Text(stringResource(R.string.dp_setup_button)) }
            }
            result is Loaded.Loading -> Note(stringResource(R.string.loading))
            result is Loaded.Failed -> Note(stringResource(R.string.dp_failed))
            result is Loaded.Value && result.value.first -> Note(stringResource(R.string.dp_no_sim))
            !access -> {
                Note(stringResource(R.string.dp_no_access))
                TextButton(onClick = { Actions.usageAccess(context) }) { Text(stringResource(R.string.dp_grant)) }
            }
            result is Loaded.Value -> {
                val reading = result.value.second
                if (reading == null) Note(stringResource(R.string.dp_failed)) else {
                    val limit = (settings.dataPlanGb.toDouble() * 1_000_000_000).toLong()
                    Text(stringResource(R.string.dp_used, Format.bytes(reading.used).toString(), Format.bytes(limit).toString()))
                    LinearProgressIndicator(progress = { (reading.used.toDouble() / limit).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    val forecast = DataPlan.forecast(cycle, now, reading.completed, reading.used, limit)
                    Note(when {
                        reading.used >= limit -> stringResource(R.string.dp_reached)
                        !DataPlan.hasForecast(cycle, now) -> stringResource(R.string.dp_too_early)
                        forecast != null -> stringResource(R.string.dp_forecast, forecast.format(DateTimeFormatter.ofPattern("d MMM")))
                        else -> stringResource(R.string.dp_under)
                    })
                    if (reading.used == 0L) Note(stringResource(R.string.dp_no_usage))
                    reading.apps.forEach { a ->
                        Text(stringResource(R.string.dp_app, a.label, Format.bytes(a.bytes).toString(), "${(100.0 * a.background / a.bytes).toInt().coerceIn(0, 100)}%"))
                    }
                    Note(stringResource(R.string.dp_note))
                    TextButton(onClick = { Actions.dataUsage(context) }) { Text(stringResource(R.string.dp_android)) }
                    TextButton(onClick = onSettings) { Text(stringResource(R.string.dp_change)) }
                }
            }
        }
    }
}
