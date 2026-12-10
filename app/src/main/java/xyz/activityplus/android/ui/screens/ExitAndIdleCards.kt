package xyz.activityplus.android.ui.screens

import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.ExitLog
import xyz.activityplus.android.data.ExitStore
import xyz.activityplus.android.pro.DeviceIdleParser
import xyz.activityplus.android.pro.ProShell
import xyz.activityplus.android.pro.ShellService
import xyz.activityplus.android.service.ExitLogSampler
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.rememberResumes
import xyz.activityplus.android.ui.theme.Metric

@Composable
fun ExitLogCard(onPro: () -> Unit) {
    val context = LocalContext.current
    val resumes = rememberResumes()
    val granted = remember(resumes) { ExitLogSampler.hasGrant(context) }
    val loaded = rememberLoadedResult(granted, refresh = resumes) { if (ExitStore.exists(context)) ExitStore.get(context).recent(System.currentTimeMillis()) else emptyList() }
    val exits = loaded.valueOrNull
    var selected by remember { mutableStateOf<String?>(null) }
    Card {
        CardHeader(stringResource(R.string.exits_title), Metric.Energy)
        Spacer(Modifier.height(8.dp))
        when {
            Build.VERSION.SDK_INT < 30 -> Note(stringResource(R.string.exits_unsupported))
            !granted -> { Note(stringResource(R.string.exits_grant)); Button(onClick = onPro) { Text(stringResource(R.string.exits_pro)) } }
            exits == null -> LoadNote(loaded)
            exits.isEmpty() -> Note(stringResource(R.string.exits_empty))
            else -> {
                Note(stringResource(R.string.exits_explain))
                val groups = exits.filter { ExitLog.classify(it) != ExitLog.Category.NORMAL }.groupBy { it.pkg }
                    .entries.sortedWith(compareByDescending<Map.Entry<String, List<ExitLog.Exit>>> { e -> e.value.count { ExitLog.classify(it) == ExitLog.Category.PROBLEM } }.thenByDescending { it.value.size })
                if (groups.isEmpty()) Note(stringResource(R.string.exits_none))
                groups.forEach { (pkg, rows) ->
                    val problems = rows.count { ExitLog.classify(it) == ExitLog.Category.PROBLEM }
                    val system = rows.size - problems
                    androidx.compose.material3.TextButton(onClick = { selected = if (selected == pkg) null else pkg }) {
                        Text(stringResource(R.string.exits_row, appName(context, pkg, emptyMap()), problems, system))
                    }
                    if (selected == pkg) ExitDetails(rows)
                }
            }
        }
    }
}

@Composable
private fun ExitDetails(exits: List<ExitLog.Exit>) {
    val context = LocalContext.current
    exits.forEach { e ->
        Note(android.text.format.DateUtils.formatDateTime(context, e.timestamp, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME) + " · " +
            stringResource(if (ExitLog.classify(e) == ExitLog.Category.PROBLEM) R.string.exits_problem else R.string.exits_system) + " · " + e.description.ifBlank { "–" })
    }
}

@Composable
fun AppExitSection(pkg: String) {
    val context = LocalContext.current
    val loaded = rememberLoadedResult(pkg) { if (ExitStore.exists(context)) ExitStore.get(context).recent(System.currentTimeMillis()).filter { it.pkg == pkg && ExitLog.classify(it) != ExitLog.Category.NORMAL } else emptyList() }
    val exits = loaded.valueOrNull
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.exits_title))
    when {
        Build.VERSION.SDK_INT < 30 -> Note(stringResource(R.string.exits_unsupported))
        !ExitLogSampler.hasGrant(context) -> Note(stringResource(R.string.exits_grant))
        exits == null -> LoadNote(loaded)
        exits.isEmpty() -> Note(stringResource(R.string.exits_empty))
        else -> ExitDetails(exits)
    }
}

private data class IdleData(val packages: Set<String>?, val own: Boolean, val night: Map<String, Long>?)

@Composable
fun BatteryExemptCard(onPro: () -> Unit) {
    val context = LocalContext.current
    val resumes = rememberResumes()
    val access = remember(resumes) { ProShell.hasComputerGrant(context) }
    val loaded = rememberLoadedResult(access, refresh = resumes) {
        val own = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        val packages = if (access) runCatching { DeviceIdleParser.parse(ProShell.readWithGrant(context, ShellService.DEVICE_IDLE)) }.getOrNull() else null
        val night = loadWakeups(context)?.night?.associate { it.pkg to it.counters.wakeups }
        IdleData(packages, own, night)
    }
    val data = loaded.valueOrNull
    Card {
        CardHeader(stringResource(R.string.idle_title), Metric.Energy)
        Spacer(Modifier.height(8.dp))
        Note(stringResource(R.string.idle_legitimate))
        when {
            data == null -> LoadNote(loaded)
            !access -> { Note(stringResource(R.string.exits_grant)); Button(onClick = onPro) { Text(stringResource(R.string.exits_pro)) } }
            data.packages == null -> Note(stringResource(R.string.idle_failed))
            else -> {
                if (data.packages.isEmpty()) Note(stringResource(R.string.idle_none))
                data.packages.sortedWith(compareByDescending<String> { data.night?.get(it) ?: 0L }.thenBy { it }).forEach { pkg ->
                    val count = data.night?.get(pkg)
                    Note(if (count != null) pluralStringResource(R.plurals.idle_woke, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), appName(context, pkg, emptyMap()), count) else appName(context, pkg, emptyMap()))
                }
            }
        }
        data?.let { Note(stringResource(if (it.own) R.string.idle_own_yes else R.string.idle_own_no)) }
        Button(onClick = { Actions.batteryOptimizations(context) }) { Text(stringResource(R.string.idle_open)) }
    }
}
