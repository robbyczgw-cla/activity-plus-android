package xyz.activityplus.android.ui.screens

import xyz.activityplus.android.ui.components.LARGE_TEXT
import xyz.activityplus.android.ui.components.TileHeader
import androidx.compose.ui.platform.LocalDensity
import xyz.activityplus.android.ui.components.HeroBanner
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.WarningAmber
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.text.format.DateUtils
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.runtime.saveable.rememberSaveable
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.components.LinkCard
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import xyz.activityplus.android.ui.rememberReportMinute
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.R
import xyz.activityplus.android.Tab
import xyz.activityplus.android.core.ChargeStatus
import xyz.activityplus.android.core.Diagnosis
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.Glance
import xyz.activityplus.android.core.Interrupters
import xyz.activityplus.android.core.SinceUpdate
import xyz.activityplus.android.core.SensorLog
import xyz.activityplus.android.core.Snapshot
import xyz.activityplus.android.core.Thermal
import xyz.activityplus.android.core.ThermalStatus
import xyz.activityplus.android.core.Transport
import xyz.activityplus.android.core.WakeLimit
import xyz.activityplus.android.core.WeeklyReport
import xyz.activityplus.android.data.Monitor
import xyz.activityplus.android.data.WeeklyLoader
import xyz.activityplus.android.ui.FindingText
import xyz.activityplus.android.ui.WeeklyText
import xyz.activityplus.android.ui.app
import xyz.activityplus.android.ui.components.Badge
import xyz.activityplus.android.ui.components.BigValue
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.Meter
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.Sparkline
import xyz.activityplus.android.ui.components.StatLine
import xyz.activityplus.android.ui.rememberLive
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.rememberLoaded
import xyz.activityplus.android.ui.rememberResumes
import xyz.activityplus.android.ui.rememberSettings
import xyz.activityplus.android.ui.rememberUsageAccess
import xyz.activityplus.android.ui.theme.Metric
import kotlin.math.abs

@Composable
fun OverviewScreen(onOpen: (Tab) -> Unit, onSettings: () -> Unit, onTool: (Tab?, String) -> Unit) {
    var searching by rememberSaveable { mutableStateOf(false) }
    if (searching) ToolFinder(onOpen, onSettings, onDismiss = { searching = false }, onTool = onTool)
    val context = LocalContext.current
    val (s, series) = rememberLive()
    val settings = rememberSettings()
    val access = rememberUsageAccess()
    // Reload the per-app part once a minute; the live cards update every tick.
    val minute = rememberReportMinute()
    val dataResult = rememberLoadedResult(access, refresh = minute) { loadApps(1, withStorage = false) }
    val data = dataResult.valueOrNull
    val check = if (dataResult is Loaded.Failed) Loaded.Failed else rememberFindings(s, data, minute)
    val findings = check.valueOrNull.orEmpty()
    // Reloaded on every return: the user may have just allowed unrestricted battery.
    val resumes = rememberResumes()
    val interruption = rememberLoaded(refresh = resumes) { loadInterruption(context) }
    var dismissed by remember { mutableStateOf(false) }
    // Monday to Wednesday, once the last week has enough data.
    val weekly = rememberLoaded(access) {
        if (WeeklyReport.cardDay(System.currentTimeMillis())) WeeklyLoader.load(context).takeIf { it.report.enough } else null
    }
    val night = rememberNightCheck(morningOnly = true).valueOrNull
    val weeklyHeadline = weekly?.let { WeeklyText.headline(context, it) }
    // The verdict above already says its top finding; the two items are what comes after it.
    val worthALook = Glance.worthALook(
        Glance.Facts(night = nightFact(night), findings = findings, morning = true),
        skip = setOfNotNull(verdictFinding(findings)?.let(Glance::findingKey)),
    )

    Screen(
        title = stringResource(R.string.app_name),
        subtitle = remember(context, minute) {
            DateUtils.formatDateTime(
                context, System.currentTimeMillis(),
                DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR,
            )
        },
        action = {
            Row {
                IconButton(onClick = { searching = true }) {
                    Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.find_tools))
                }
                ShareReportIconButton()
                IconButton(onClick = onSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings))
                }
            }
        },
    ) {
        item(key = "check", fullWidth = true) { Verdict(check, data, settings.fahrenheit, settings.live, onOpen) }
        if (!access) item(key = "access", fullWidth = true) {
            LinkCard(Icons.Outlined.Apps, Metric.Cpu, stringResource(R.string.today_access),
                stringResource(R.string.access_button)) { Actions.usageAccess(context) }
        } else if (data != null && data.apps.isNotEmpty()) item(key = "today", fullWidth = true) {
            TodayStrip(data) { onTool(Tab.APPS, it.name) }
        }
        if (interruption != null && !dismissed) item {
            InterruptionCard(interruption) {
                app.prefs.setInterruptionDismissed(System.currentTimeMillis())
                dismissed = true
            }
        }
        if (s == null) {
            item { Note(stringResource(R.string.loading)) }
            return@Screen
        }
        // The four live cards. CPU clock and temperature live on the hardware page, the busiest apps
        // on the battery page, last night on the battery page too (and in "worth a look" when it went wrong).
        item {
            CardRow(
                { BatteryCard(s, series, settings.fahrenheit) { onOpen(Tab.BATTERY) } },
                { MemoryCard(s, series) { onTool(Tab.HISTORY, HistoryMetric.MEMORY.name) } },
            )
        }
        item {
            CardRow(
                { NetworkCard(s, series, settings.bits) { onTool(Tab.HISTORY, HistoryMetric.NETWORK.name) } },
                { StorageCard(s) { onOpen(Tab.STORAGE) } },
            )
        }
        if (worthALook.isNotEmpty()) item {
            WorthALookCard(worthALook, settings.fahrenheit) {
                when (it) {
                    is Glance.Target.OnScreen -> onTool(Tab.BATTERY, it.card.key)
                    is Glance.Target.Page -> onOpen(it.page.tab())
                }
            }
        }
        // Entry rows to the pages that are not in the navigation bar; each says what is behind it.
        item {
            EntryCard(
                Icons.Outlined.CalendarMonth, Metric.Cpu, stringResource(R.string.weekly_title),
                weeklyHeadline ?: stringResource(R.string.glance_weekly_caption),
            ) { onOpen(Tab.WEEKLY) }
        }
        item { SensorLogEntryCard(onOpen, hint = true) }
    }
}

/** Builds the diagnosis input from the live snapshot and today's per-app data. */
fun diagnose(
    context: Context, s: Snapshot, data: AppsData, wakeLimit: Map<String, WakeLimit.Verdict> = emptyMap(),
    sinceUpdate: List<Pair<SinceUpdate.Result, String>> = emptyList(),
    throttlers: List<Pair<Thermal.AppHeat, String>> = emptyList(),
    backgroundLocation: List<Pair<SensorLog.BackgroundUse, String>> = emptyList(),
    repeated: List<Diagnosis.Finding> = emptyList(),
): List<Diagnosis.Finding> {
    val animator = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    // Sorted again (stable): a repeated crash is a warning and must not stand before a BAD finding.
    return (repeated + Diagnosis.run(
        Diagnosis.Input(
            storageFreeBytes = s.storage.freeBytes,
            storageTotalBytes = s.storage.totalBytes,
            memAvailableBytes = s.memory.availableBytes,
            memThresholdBytes = s.memory.thresholdBytes,
            lowMemory = s.memory.lowMemory,
            thermal = s.thermal.status,
            batteryTempC = s.battery.temperatureC,
            powerSave = s.powerSave,
            uptimeSeconds = s.uptimeSeconds,
            healthFraction = s.battery.healthFraction,
            batteryHealth = s.battery.health,
            animatorScale = animator,
            foregroundLabel = s.foregroundPackage?.let { appName(context, it, data.labels) },
            apps = data.apps,
            energy = data.energy,
            capacityMah = s.battery.estimatedFullMah ?: s.battery.designMah,
            voltage = s.battery.voltageV,
            nowMillis = s.timeMillis,
            ownPackage = context.packageName,
            // A VPN runs its service all day on purpose. Visible to us because the manifest queries android.net.VpnService.
            vpnPackages = context.packageManager.queryIntentServices(Intent(VpnService.SERVICE_INTERFACE), 0)
                .mapNotNull { it.serviceInfo?.packageName }.toSet(),
            wakeLimit = wakeLimit.values.map { it to appName(context, it.pkg, data.labels) },
            sinceUpdate = sinceUpdate,
            throttlers = throttlers,
            backgroundLocation = backgroundLocation,
            usualData = data.usual.data,
            dozeAlarms = cachedDozeAlarms(context, data.labels),
            // Today's counts come from the same pass as data.apps (see loadApps).
            noisyApps = Interrupters.noisy(data.interruptions.on(ActivityPlusApp.dayKey(s.timeMillis)))
                .map { it to appName(context, it.pkg, data.labels) },
        )
    )).sortedByDescending { it.severity }
}

/** The finding the verdict card tells: the first warning, else the app that used the most. */
private fun verdictFinding(findings: List<Diagnosis.Finding>): Diagnosis.Finding? =
    findings.firstOrNull { it.severity >= Diagnosis.Severity.WARN }
        ?: findings.firstOrNull { it.kind == Diagnosis.Kind.TOP_DRAIN_APP }

@Composable
internal fun Verdict(
    check: Loaded<List<Diagnosis.Finding>>, data: AppsData?, fahrenheit: Boolean, live: Boolean, onOpen: (Tab) -> Unit,
) {
    val findings = check.valueOrNull.orEmpty()
    val context = LocalContext.current
    val top = verdictFinding(findings)
    val label = stringResource(R.string.today_check)
    val open = { onOpen(Tab.DIAGNOSIS) }
    if (check !is Loaded.Value) {
        val failed = check is Loaded.Failed
        HeroBanner(
            label, stringResource(if (failed) R.string.fix063_read_failed else R.string.diag_checking),
            if (failed) Icons.Outlined.WarningAmber else Icons.Outlined.HourglassEmpty,
            onClickLabel = stringResource(R.string.a11y_open_diagnosis), onClick = open,
        )
    } else if (top != null) {
        val t = FindingText.of(context, top, fahrenheit)
        val icon = if (top.severity >= Diagnosis.Severity.WARN) Icons.Outlined.WarningAmber else Icons.Outlined.Insights
        val more = findings.size - 1
        HeroBanner(
            label, t.title, icon, body = t.body,
            footer = if (more > 0) context.resources.getQuantityString(R.plurals.verdict_more, more, more) else null,
            onClickLabel = stringResource(R.string.a11y_open_diagnosis), onClick = open,
        )
    } else {
        val busiest = remember(data) { topApp(context, data)?.takeIf { it.mwh >= 1 } }
        HeroBanner(
            label, stringResource(R.string.verdict_fine), Icons.Outlined.CheckCircle,
            body = when {
                !live -> stringResource(R.string.today_paused)
                busiest == null -> stringResource(R.string.today_quiet)
                else -> stringResource(
                    R.string.verdict_fine_busiest, data?.labels?.get(busiest.pkg) ?: busiest.pkg,
                    Format.energy(busiest.mwh).toString(),
                )
            },
            onClickLabel = stringResource(R.string.a11y_open_diagnosis), onClick = open,
        )
    }
}

@Composable
private fun CardRow(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    // Large text needs the whole width: in half of it titles and values were cut.
    if (LocalDensity.current.fontScale >= LARGE_TEXT) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { left(); right() }
        return
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight()) { left() }
        Box(Modifier.weight(1f).fillMaxHeight()) { right() }
    }
}

@Composable
private fun MetricCard(
    title: String, color: Color, icon: ImageVector, caption: String?, onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(Modifier.fillMaxWidth().fillMaxHeight(), onClick = onClick) {
        TileHeader(title, color, icon, caption)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun BatteryCard(s: Snapshot, series: Monitor.Series, fahrenheit: Boolean, onClick: () -> Unit) {
    val b = s.battery
    val power = b.powerMw
    MetricCard(
        stringResource(R.string.card_battery), Metric.Energy, Icons.Outlined.BatteryChargingFull,
        Format.percent(b.levelFraction), onClick,
    ) {
        BigValue(power?.let { Format.watts(abs(it)) })
        Note(
            when {
                power == null -> stringResource(R.string.battery_no_current)
                b.status == ChargeStatus.CHARGING -> stringResource(R.string.battery_charging)
                power < 0 -> stringResource(R.string.battery_drawing)
                else -> stringResource(R.string.battery_on_adapter)
            }
        )
        Spacer(Modifier.height(8.dp))
        Sparkline(
            series.power.map { it?.let { p -> abs(p) } }, Metric.Energy, height = 34.dp,
            label = stringResource(R.string.a11y_series_power), format = { Format.watts(it).toString() },
        )
        Spacer(Modifier.height(6.dp))
        if (b.temperatureC != 0.0) StatLine(stringResource(R.string.metric_temperature), Format.temperature(b.temperatureC, fahrenheit).toString())
    }
}

@Composable
private fun MemoryCard(s: Snapshot, series: Monitor.Series, onClick: () -> Unit) {
    val m = s.memory
    MetricCard(
        stringResource(R.string.card_memory), Metric.Memory, Icons.Outlined.Memory,
        stringResource(R.string.memory_of, Format.bytes(m.totalBytes).toString()), onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BigValue(Format.bytes(m.usedBytes))
            if (m.lowMemory) {
                Spacer(Modifier.width(6.dp)); Badge(stringResource(R.string.memory_low), Metric.Warn)
            }
        }
        Note(stringResource(R.string.memory_in_use))
        Spacer(Modifier.height(8.dp))
        Sparkline(
            series.memory, Metric.Memory, height = 34.dp, max = 1.0,
            label = stringResource(R.string.a11y_series_memory), format = { Format.percent(it) },
        )
        Spacer(Modifier.height(6.dp))
        StatLine(stringResource(R.string.memory_available), Format.bytes(m.availableBytes).toString())
    }
}

@Composable
private fun NetworkCard(s: Snapshot, series: Monitor.Series, bits: Boolean, onClick: () -> Unit) {
    val n = s.network
    MetricCard(
        stringResource(R.string.card_network), Metric.Network, Icons.Outlined.Language,
        stringResource(
            when (n.transport) {
                Transport.WIFI -> R.string.net_wifi
                Transport.CELLULAR -> R.string.net_mobile
                Transport.ETHERNET -> R.string.net_ethernet
                Transport.VPN -> R.string.net_vpn
                Transport.NONE -> R.string.net_offline
            }
        ),
        onClick,
    ) {
        BigValue(Format.rate(n.rxBytesPerSecond, bits))
        Note(stringResource(R.string.net_down))
        Spacer(Modifier.height(8.dp))
        Sparkline(
            series.rx, Metric.Network, height = 34.dp,
            label = stringResource(R.string.a11y_series_download), format = { Format.rate(it, bits).toString() },
        )
        Spacer(Modifier.height(6.dp))
        StatLine(stringResource(R.string.net_up), Format.rate(n.txBytesPerSecond, bits).toString())
    }
}

@Composable
private fun StorageCard(s: Snapshot, onClick: () -> Unit) {
    val st = s.storage
    MetricCard(
        stringResource(R.string.card_storage), Metric.Disk, Icons.Outlined.SdStorage,
        stringResource(R.string.storage_of, Format.bytes(st.totalBytes).toString()), onClick,
    ) {
        BigValue(Format.bytes(st.freeBytes))
        Note(stringResource(R.string.storage_free))
        // As tall as the charts next to it, so the lines below stand on one level.
        Spacer(Modifier.height(21.dp))
        Meter(1 - st.freeFraction, if (st.freeFraction < 0.1) Metric.Heat else Metric.Disk, height = 10.dp, label = stringResource(R.string.item_storage_used))
        Spacer(Modifier.height(17.dp))
        StatLine(stringResource(R.string.storage_used), Format.bytes(st.usedBytes).toString())
    }
}

@Composable
fun thermalLabel(status: ThermalStatus): String = stringResource(
    when (status) {
        ThermalStatus.NONE -> R.string.thermal_none
        ThermalStatus.LIGHT -> R.string.thermal_light
        ThermalStatus.MODERATE -> R.string.thermal_moderate
        ThermalStatus.SEVERE -> R.string.thermal_severe
        else -> R.string.thermal_critical
    }
)

fun loadRepeatedExits(context: Context, now: Long): List<Diagnosis.Finding> {
    return if (xyz.activityplus.android.service.ExitLogSampler.hasGrant(context) && xyz.activityplus.android.data.ExitStore.exists(context)) {
        xyz.activityplus.android.data.ExitStore.get(context).recent(now).groupBy { it.pkg }.filterValues { xyz.activityplus.android.core.ExitLog.repeated(it) }.map { (pkg, exits) ->
            Diagnosis.Finding(Diagnosis.Kind.REPEATED_EXITS, Diagnosis.Severity.WARN, Diagnosis.Fix.APP_INFO, pkg, appName(context, pkg, emptyMap()), mapOf("count" to exits.count { it.reason in 4..6 }.toDouble()))
        }
    } else emptyList()
}
