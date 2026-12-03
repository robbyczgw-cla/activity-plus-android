package xyz.activityplus.android.ui.screens

import android.app.ActivityManager
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageStatsManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.Build
import android.os.health.SystemHealthManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.activityplus.android.BuildConfig
import xyz.activityplus.android.R
import xyz.activityplus.android.core.ExitLog
import xyz.activityplus.android.core.ForegroundTracker
import xyz.activityplus.android.core.CrashLog
import xyz.activityplus.android.core.SelfTest
import xyz.activityplus.android.data.BatteryPassportReader
import xyz.activityplus.android.data.InterruptionReader
import xyz.activityplus.android.data.PowerMonitors
import xyz.activityplus.android.pro.*
import xyz.activityplus.android.pro.DeviceIdleParser
import xyz.activityplus.android.pro.ProShell.ready
import xyz.activityplus.android.ui.components.Card

private data class Check(val name: String, val state: SelfTest.State, val detail: String = "")
private data class Checks(val rows: List<Check>, val raw: String, val packages: Set<String>, val crash: CrashLog.Crash? = null)

private suspend fun collectSelfTest(c: Context): Checks {
    val rows = mutableListOf<Check>()
    val raw = StringBuilder()
    val packages = runCatching { c.packageManager.getInstalledApplications(0).map { it.packageName }.toMutableSet() }.getOrDefault(mutableSetOf())
    fun add(name: String, block: () -> Pair<SelfTest.State, String>) {
        val result = try { block() } catch (e: SecurityException) { SelfTest.State.NOT_ALLOWED to reason(e) }
        catch (e: Exception) { SelfTest.State.UNREADABLE to reason(e) }
        rows += Check(name, result.first, result.second)
    }
    val works = SelfTest.State.WORKS
    val empty = SelfTest.State.EMPTY
    val grant = SelfTest.State.NEEDS_GRANT
    val absent = SelfTest.State.NOT_ON_PHONE
    val now = System.currentTimeMillis()
    add(c.getString(R.string.st_usage)) {
        if (!ForegroundTracker.hasUsageAccess(c)) grant to "" else {
            val list = c.getSystemService(UsageStatsManager::class.java).queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86_400_000L, now)
            (if (list.isEmpty()) empty else works) to "${list.size} apps"
        }
    }
    add(c.getString(R.string.st_interruptions)) {
        if (!ForegroundTracker.hasUsageAccess(c)) grant to "" else {
            val (week, types) = InterruptionReader.selfTest(c, now)
            val apps = week.total()
            val top = apps.take(3).joinToString { "${it.pkg} ${it.times}/${it.screenOn}" }
            // Empty, not broken: with zero events the integrator reads the type counts to tell why.
            (if (week.events == 0) empty else works) to "${week.events} events from ${apps.size} apps, " +
                "${apps.sumOf { it.screenOn }} followed by screen on, ${week.usedDays} days of use, " +
                "top (times/screen on): ${top.ifEmpty { "-" }}, event types $types, API ${Build.VERSION.SDK_INT}"
        }
    }
    add(c.getString(R.string.st_network)) {
        if (!ForegroundTracker.hasUsageAccess(c)) grant to "" else {
            val stats = c.getSystemService(NetworkStatsManager::class.java).querySummaryForDevice(ConnectivityManager.TYPE_WIFI, null, now - 86_400_000L, now)
            works to "${stats.rxBytes + stats.txBytes} bytes"
        }
    }
    add(c.getString(R.string.st_battery_props)) {
        val b = c.getSystemService(BatteryManager::class.java)
        val current = b.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val counter = b.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val p = c.getSharedPreferences("gauge_units", Context.MODE_PRIVATE)
        fun unit(key: String, micro: String, milli: String) = if (!p.contains(key)) "?" else if (p.getBoolean(key, true)) micro else milli
        val valid = listOf(current, counter).any { it != Long.MIN_VALUE && it != Int.MIN_VALUE.toLong() }
        (if (valid) works else absent) to "current=$current (${unit("current_micro", "µA", "mA")}), counter=$counter (${unit("counter_micro", "µAh", "mAh")})"
    }
    var capacity: Double? = null
    add(c.getString(R.string.st_capacity)) {
        capacity = runCatching {
            val cls = Class.forName("com.android.internal.os.PowerProfile")
            val profile = cls.getConstructor(Context::class.java).newInstance(c)
            (cls.getMethod("getBatteryCapacity").invoke(profile) as Double).takeIf { it > 100 }
        }.getOrNull()
        (if (capacity == null) absent else works) to "${capacity ?: "?"} mAh"
    }
    add(c.getString(R.string.st_passport)) {
        val p = BatteryPassportReader.read(c)
        val values = listOf(p.manufactureDate, p.firstUseDate, p.chargingPolicy, p.stateOfHealth, p.partStatus).filterNotNull().filter { it != Long.MIN_VALUE && it != Int.MIN_VALUE.toLong() }
        (if (values.isNotEmpty() || p.cycles != null || p.capacityLevel != null) works else if (!p.statsGranted) grant else absent) to "${values.size} properties, cycles=${p.cycles ?: "?"}"
    }
    add(c.getString(R.string.st_health_own)) {
        val stats = c.getSystemService(SystemHealthManager::class.java).takeMyUidSnapshot()
        works to "${stats.dataType}"
    }
    add(c.getString(R.string.st_health_apps)) {
        if (!ProShell.hasBatteryStats(c)) grant to "" else {
            val reading = HealthReader.read(c)
            val count = reading?.snapshot?.byUid?.size ?: 0
            (if (count == 0) empty else works) to "$count apps"
        }
    }
    val monitors = runCatching { PowerMonitors.read(c) }.getOrNull()
    rows += Check(c.getString(R.string.st_monitors), if (!PowerMonitors.possible()) absent else if (monitors == null) absent else works, "${monitors?.size ?: 0} monitors")
    add(c.getString(R.string.st_exits)) {
        if (Build.VERSION.SDK_INT < 30) absent to "" else if (c.checkSelfPermission("android.permission.DUMP") != android.content.pm.PackageManager.PERMISSION_GRANTED) grant to "" else {
            // All launcher apps, like the sampler: any single app may simply never have exited.
            val am = c.getSystemService(ActivityManager::class.java)
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = c.packageManager.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }.distinct()
            val exits = apps.flatMap { pkg ->
                am.getHistoricalProcessExitReasons(pkg, 0, 16).map { ExitLog.Exit(pkg, it.timestamp, it.pid, it.reason, it.importance, it.description.orEmpty()) }
            }
            val problems = exits.count { ExitLog.classify(it) == ExitLog.Category.PROBLEM }
            (if (exits.isEmpty()) empty else works) to "${exits.size} records in ${apps.size} apps, $problems problems, by reason ${exits.groupingBy { it.reason }.eachCount().toSortedMap()}"
        }
    }
    val commands = listOf(c.getString(R.string.st_report) to ShellService.BATTERY, c.getString(R.string.st_appops) to ShellService.APP_OPS, c.getString(R.string.st_alarms) to ShellService.ALARMS, c.getString(R.string.st_jobs) to ShellService.JOBS, c.getString(R.string.st_thermal) to ShellService.THERMAL, c.getString(R.string.st_idle) to ShellService.DEVICE_IDLE)
    for ((name, command) in commands) {
        if (!ProShell.access(c).ready) { rows += Check(name, grant); continue }
        try {
            val text = ProShell.run(c, command)
            val excerpt = if (command == ShellService.BATTERY) text.lineSequence().filter { line -> line.split(',').getOrNull(3) in setOf("bt", "pws", "pwi", "uid") }.joinToString("\n") else text.lineSequence().take(80).joinToString("\n")
            raw.append("\n--- $name ---\n").append(excerpt).append('\n')
            var detail = ""
            var biggest: Double? = null
            val (recognised, count) = when (command) {
                ShellService.BATTERY -> {
                    val report = ProParser.batteryCheckin(text, capacity)
                    packages.addAll(report.packages.values.flatten())
                    val confirmed = knownUnitScale(c)
                    biggest = report.inUnit(confirmed ?: 1.0).biggest
                    detail = "${report.byUid.size} apps, left out ${report.broken.size} apps and ${report.brokenSystem} above the report's own total, max=${report.biggest}, detected=${report.detectedUnit ?: "?"}, confirmed=${confirmed ?: "?"}, units/mAh"
                    (report.byUid.isNotEmpty() || report.system.isNotEmpty()) to (report.byUid.size + report.system.size)
                }
                ShellService.ALARMS -> { val n = AlarmParser.parse(text).alarms.size; detail = "$n alarms, ${text.length} chars"; AlarmParser.recognised(text) to n }
                ShellService.JOBS -> { val n = JobParser.parse(text, ZoneId.systemDefault()).jobs.size; detail = "$n jobs"; JobParser.recognised(text) to n }
                ShellService.APP_OPS -> { val n = AppOpsParser.parse(text, now).packages.size; detail = "$n apps"; (n > 0) to n }
                ShellService.THERMAL -> { val p = ThermalParser.parse(text); val n = p.sensors.size + p.cooling.size + if (p.status != null) 1 else 0; detail = "${p.sensors.size} sensors, status=${p.status ?: "?"}"; (n > 0) to n }
                // Parsed as the exemption card parses it: null means the report's format was not recognised.
                else -> { val exempt = DeviceIdleParser.parse(text); detail = exempt?.let { "${it.size} user apps exempt" } ?: "format not recognised"; (exempt != null) to (exempt?.size ?: 0) + 1 }
            }
            rows += Check(name, SelfTest.reportState(text, recognised, count, biggest, capacity), detail)
        } catch (e: SecurityException) { rows += Check(name, SelfTest.State.NOT_ALLOWED, reason(e)) }
        catch (e: Exception) { rows += Check(name, SelfTest.State.UNREADABLE, reason(e)) }
    }
    // Last, so it is in every report: Android closes a crashing app without a word.
    val crash = CrashLog.read(c)
    rows += Check(c.getString(R.string.st_crash), if (crash == null) SelfTest.State.EMPTY else SelfTest.State.WORKS,
        crash?.let { java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.timeMillis)) + ", " + it.headline }.orEmpty())
    return Checks(rows, raw.toString(), packages, crash)
}

/** The error itself, for the shared report: "could not be read" alone does not tell why. */
private fun reason(e: Exception) = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(120)}"

@Composable
fun SelfTestScreen() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var checks by remember { mutableStateOf<Checks?>(null) }
    var running by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    var includeApps by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.ID}), Activity+ ${BuildConfig.VERSION_NAME}"
    fun stateText(state: SelfTest.State): String = c.getString(when (state) {
        SelfTest.State.WORKS -> R.string.selftest_works
        SelfTest.State.EMPTY -> R.string.selftest_empty
        SelfTest.State.NOT_ALLOWED -> R.string.selftest_denied
        SelfTest.State.NEEDS_GRANT -> R.string.selftest_grant
        SelfTest.State.NOT_ON_PHONE -> R.string.selftest_absent
        SelfTest.State.IMPLAUSIBLE -> R.string.selftest_implausible
        SelfTest.State.UNREADABLE -> R.string.selftest_unreadable
    })
    // Remembered: masking runs a pattern per installed app over the whole report, and this screen
    // recomposes with every button state.
    val text = remember(checks, includeApps) { checks?.let { result -> SelfTest.mask(device + "\n\n" + result.rows.joinToString("\n") { "${it.name}: ${stateText(it.state)} — ${it.detail}" } + "\n" + result.raw, includeApps, result.packages) +
        result.crash?.let { crash -> "\n--- Crash (${crash.thread}) ---\n" + CrashLog.forShare(crash.trace) { SelfTest.mask(it, includeApps, result.packages) } + "\n" }.orEmpty() } ?: "" }
    Screen(title = stringResource(R.string.selftest_title), subtitle = device) {
        item { Card {
            Button(enabled = !running, onClick = { running = true; error = false; scope.launch { try { checks = withContext(Dispatchers.IO) { collectSelfTest(c) } } catch (_: Exception) { error = true } finally { running = false } } }) { Text(stringResource(if (running) R.string.selftest_running else R.string.selftest_run)) }
            if (error) Text(stringResource(R.string.selftest_error))
            if (checks == null) Text(stringResource(R.string.selftest_intro))
            if (checks != null) Button(onClick = { preview = true }) { Text(stringResource(R.string.selftest_share)) }
        } }
        checks?.rows?.forEach { row -> item { Card { Text(row.name); Text("${stateText(row.state)}${if (row.detail.isEmpty()) "" else " — ${row.detail}"}") } } }
    }
    if (preview) AlertDialog(
        onDismissRequest = { preview = false },
        title = { Text(stringResource(R.string.selftest_preview)) },
        text = { Column { Row(Modifier.fillMaxWidth()) { Text(stringResource(R.string.selftest_names), Modifier.weight(1f)); Switch(includeApps, { includeApps = it }) }; Column(Modifier.heightIn(max = 400.dp).dialogContent()) { Text(text) } } },
        confirmButton = { TextButton(onClick = {
            scope.launch {
                try {
                val intent = withContext(Dispatchers.IO) {
                    val dir = File(c.cacheDir, "share").apply { mkdirs() }
                    val file = File.createTempFile("selftest-", ".txt", dir).apply { writeText(text) }
                    val uri = FileProvider.getUriForFile(c, "${c.packageName}.share", file)
                    Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri); clipData = ClipData.newRawUri(null, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                c.startActivity(Intent.createChooser(intent, c.getString(R.string.selftest_share)))
                } catch (_: Exception) { error = true; preview = false }
            }
        }) { Text(stringResource(R.string.selftest_share)) } },
        dismissButton = { TextButton(onClick = { preview = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
