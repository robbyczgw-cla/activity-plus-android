package xyz.activityplus.android.ui.screens

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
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
import xyz.activityplus.android.ui.components.CardHeader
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
import xyz.activityplus.android.ui.theme.BannerBrush
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.Metric
import kotlin.math.abs

@Composable
fun OverviewScreen(onOpen: (Tab) -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val (s, series) = rememberLive()
    val settings = rememberSettings()
    val access = rememberUsageAccess()
    // Reload the per-app part once a minute; the live cards update every tick.
    val minute = remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000); minute.intValue++
        }
    }
    val dataResult = rememberLoadedResult(access, refresh = minute.intValue) { loadApps(1, withStorage = false) }
    val data = dataResult.valueOrNull
    val findings = rememberFindings(s, data, minute.intValue)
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
        subtitle = s?.let { stringResource(R.string.overview_subtitle, Build.MODEL, Format.duration(it.uptimeSeconds)) },
        action = {
            Row {
                ShareReportIconButton()
                IconButton(onClick = onSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings))
                }
            }
        },
    ) {
        if (!access) item { UsageAccessCard() }
        item { Verdict(findings, data, settings.fahrenheit, onOpen) }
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
                { MemoryCard(s, series) { onOpen(Tab.HISTORY) } },
            )
        }
        item {
            CardRow(
                { NetworkCard(s, series, settings.bits) { onOpen(Tab.HISTORY) } },
                { StorageCard(s) { onOpen(Tab.STORAGE) } },
            )
        }
        if (dataResult is Loaded.Failed) item { Note(stringResource(R.string.fix063_read_failed)) }
        if (data != null) item { WorthALookCard(worthALook, settings.fahrenheit) { onOpen(it.tab()) } }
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
private fun Verdict(findings: List<Diagnosis.Finding>, data: AppsData?, fahrenheit: Boolean, onOpen: (Tab) -> Unit) {
    val context = LocalContext.current
    val top = verdictFinding(findings)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(BannerBrush)
            .clickable(onClickLabel = stringResource(R.string.a11y_open_diagnosis), role = Role.Button) { onOpen(Tab.DIAGNOSIS) }
            .padding(18.dp)
    ) {
        Column {
            Text(
                stringResource(R.string.verdict_question),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(6.dp))
            if (top != null) {
                val t = FindingText.of(context, top, fahrenheit)
                Text(t.title, color = Color.White, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(t.body, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                if (findings.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        context.resources.getQuantityString(R.plurals.verdict_more, findings.size - 1, findings.size - 1),
                        color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
                    )
                }
            } else {
                Text(stringResource(R.string.verdict_fine), color = Color.White, style = MaterialTheme.typography.titleLarge)
                val busiest = data?.energy?.filterKeys { !it.startsWith("#") && it != context.packageName }?.maxByOrNull { it.value.first }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (busiest != null) stringResource(
                        R.string.verdict_fine_busiest, appName(context, busiest.key, data.labels),
                        Format.energy(busiest.value.first).toString(),
                    ) else stringResource(R.string.verdict_fine_body),
                    color = Color.White, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun CardRow(left: @Composable () -> Unit, right: @Composable () -> Unit) {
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
        CardHeader(title, color, icon, caption)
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
        Spacer(Modifier.height(6.dp))
        Sparkline(
            series.power.map { it?.let { p -> abs(p) } }, Metric.Energy, height = 36.dp,
            label = stringResource(R.string.a11y_series_power), format = { Format.watts(it).toString() },
        )
        Spacer(Modifier.height(6.dp))
        StatLine(stringResource(R.string.battery_current), b.currentMa?.let { Format.number(it, 0) + " mA" } ?: "–")
        StatLine(stringResource(R.string.battery_voltage), Format.number(b.voltageV, 2) + " V")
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
        Spacer(Modifier.height(6.dp))
        Sparkline(
            series.memory, Metric.Memory, height = 36.dp, max = 1.0,
            label = stringResource(R.string.a11y_series_memory), format = { Format.percent(it) },
        )
        Spacer(Modifier.height(6.dp))
        StatLine(stringResource(R.string.memory_available), Format.bytes(m.availableBytes).toString())
        if (m.swapTotalBytes > 0) StatLine(stringResource(R.string.memory_swap), Format.bytes(m.swapUsedBytes).toString())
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
        Spacer(Modifier.height(6.dp))
        Sparkline(
            series.rx, Metric.Network, height = 36.dp,
            label = stringResource(R.string.a11y_series_download), format = { Format.rate(it, bits).toString() },
        )
        Spacer(Modifier.height(6.dp))
        StatLine(stringResource(R.string.net_up), Format.rate(n.txBytesPerSecond, bits).toString())
        n.wifiRssi?.let { StatLine(stringResource(R.string.net_signal), "$it dBm") }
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
        Spacer(Modifier.height(14.dp))
        Meter(1 - st.freeFraction, if (st.freeFraction < 0.1) Metric.Heat else Metric.Disk, label = stringResource(R.string.item_storage_used))
        Spacer(Modifier.height(10.dp))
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
