package xyz.activityplus.android.ui.screens

import xyz.activityplus.android.ui.components.ScrollChips
import xyz.activityplus.android.ui.components.Segmented
import xyz.activityplus.android.ui.components.Meter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.AppUsage
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.Unusual
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.AppIcon
import xyz.activityplus.android.ui.FindingText
import xyz.activityplus.android.ui.components.Badge
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.StatLine
import xyz.activityplus.android.ui.components.tapRow
import xyz.activityplus.android.ui.app
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.rememberLoaded
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.rememberUsageAccess
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.Metric
import android.content.Context

enum class AppSort { BATTERY, SCREEN, DATA, BACKGROUND, STORAGE, INTERRUPTIONS }

/** One row: everything known about an app for the range, including measured battery. */
data class AppRow(val usage: AppUsage, val mwh: Double, val usualMwh: Double?, val interruptions: Int = 0,
    val unusualData: Unusual.Hit? = null, val unusualScreen: Unusual.Hit? = null,
) {
    /** "3.2×" when today is far above the app's usual day. */
    val unusual: Double? get() = usualMwh?.takeIf { it >= 50 }?.let { mwh / it }?.takeIf { it >= 2.5 && mwh >= 200 }
}

private fun AppsData.row(u: AppUsage, interruptions: Int = 0) = AppRow(
    u, energy[u.pkg]?.first ?: 0.0, usualEnergy[u.pkg], interruptions,
    unusualData = Unusual.data(u.totalBytes, usual.data[u.pkg]), unusualScreen = Unusual.screen(u.screenSeconds, usual.screen[u.pkg]),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(onPro: () -> Unit = {}, onSettings: () -> Unit = {}) {
    val access = rememberUsageAccess()
    var days by rememberSaveable { mutableStateOf(1) }
    var sort by rememberSaveable { mutableStateOf(AppSort.BATTERY) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val loaded = rememberLoadedResult(access, days) { loadApps(days, withStorage = true) }
    val data = loaded.valueOrNull
    val updatesLoaded = rememberAfterUpdates()
    val updates = updatesLoaded.valueOrNull

    val rows = data?.let { d ->
        val interruptions = d.interruptions.total().associate { it.pkg to it.times }
        d.apps.map { d.row(it, interruptions[it.pkg] ?: 0) }
            .filter {
                it.mwh > 0 || it.usage.screenSeconds > 0 || it.usage.totalBytes > 0 || it.usage.serviceSeconds > 0 ||
                    sort == AppSort.STORAGE || (sort == AppSort.INTERRUPTIONS && it.interruptions > 0)
            }
            .sortedWith(
                compareByDescending<AppRow> {
                    when (sort) {
                        AppSort.BATTERY -> it.mwh
                        AppSort.SCREEN -> it.usage.screenSeconds.toDouble()
                        AppSort.DATA -> it.usage.totalBytes.toDouble()
                        AppSort.BACKGROUND -> it.usage.backgroundBytes.toDouble() + it.usage.serviceSeconds * 1e5
                        AppSort.STORAGE -> it.usage.storageBytes.toDouble()
                        AppSort.INTERRUPTIONS -> it.interruptions.toDouble()
                    }
                }.thenByDescending { it.usage.screenSeconds }.thenByDescending { it.usage.totalBytes }
            )
    }

    Screen(title = stringResource(R.string.tab_apps), subtitle = stringResource(R.string.apps_subtitle)) {
        // The app list is what this page is for: cards with nothing to say yet go below it.
        if (!access) {
            item { UsageAccessCard() }
            return@Screen
        }
        item {
            Column {
                Segmented(listOf(1, 7), days, { if (it == 1) stringResource(R.string.range_today) else stringResource(R.string.range_7d) }) { days = it }
                Spacer(Modifier.height(6.dp))
                ScrollChips(AppSort.entries, sort, { sortLabel(it) }) { sort = it }
            }
        }
        if (rows == null) {
            item { LoadNote(loaded) }
            return@Screen
        }
        item { ProEntryCard(onPro) }
        item { NewAppProbationCard(onOpenApp = { selected = it }, onPro = onPro) }
        updates?.takeIf { it.changed.isNotEmpty() }?.let { u -> item { AfterUpdatesCard(u) { selected = it } } }
        val listed = rows.take(80)
        val most = listed.maxOfOrNull { it.barValue(sort) ?: 0.0 } ?: 0.0
        rows(listed, key = { it.usage.pkg }) { row, place ->
            AppRowView(row, sort, row.barValue(sort)?.takeIf { it > 0 && most > 0 }?.let { it / most }, place) { selected = row.usage.pkg }
        }
        updates?.takeIf { it.changed.isEmpty() }?.let { u -> item { AfterUpdatesCard(u) { selected = it } } }
        if (updatesLoaded is Loaded.Failed) item {
            UnreadCard(updatesLoaded, stringResource(R.string.su_title), Metric.Warn, Icons.Outlined.SystemUpdate)
        }
        item { CostPerHourCard() }
        data?.let { d -> item { InterruptersCard(d.interruptions, days, d.labels) } }
        item { Note(stringResource(R.string.method_apps), Modifier.padding(horizontal = 4.dp)) }
    }

    // Among all apps, not only the listed rows: an app from "After updates" may have no use in the range.
    val sel = selected?.let { pkg ->
        rows?.find { it.usage.pkg == pkg }
            ?: data?.let { d -> d.apps.find { it.pkg == pkg }?.let { d.row(it) } }
    }
    if (sel != null) {
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = LocalSurfaces.current.card) {
            AppDetail(sel, days, onPro, onSettings = { selected = null; onSettings() })
        }
    }
}

@Composable
private fun sortLabel(s: AppSort) = stringResource(
    when (s) {
        AppSort.BATTERY -> R.string.sort_battery
        AppSort.SCREEN -> R.string.sort_screen
        AppSort.DATA -> R.string.sort_data
        AppSort.BACKGROUND -> R.string.sort_background
        AppSort.STORAGE -> R.string.sort_storage
        AppSort.INTERRUPTIONS -> R.string.sort_interruptions
    }
)

/** What the thin bar of a row compares; null for the background list, whose rows show time or data, which do not compare. */
private fun AppRow.barValue(sort: AppSort): Double? = when (sort) {
    AppSort.BATTERY -> mwh
    AppSort.SCREEN -> usage.screenSeconds.toDouble()
    AppSort.DATA -> usage.totalBytes.toDouble()
    AppSort.STORAGE -> usage.storageBytes.toDouble()
    AppSort.INTERRUPTIONS -> interruptions.toDouble()
    AppSort.BACKGROUND -> null
}

private val AppSort.color get() = when (this) {
    AppSort.BATTERY, AppSort.BACKGROUND -> Metric.Energy
    AppSort.SCREEN -> Metric.Cpu
    AppSort.DATA -> Metric.Network
    AppSort.STORAGE -> Metric.Disk
    AppSort.INTERRUPTIONS -> Metric.Gpu
}

/** [share] is this row's value next to the largest in the list, null for no bar. */
@Composable
private fun AppRowView(row: AppRow, sort: AppSort, share: Double?, place: Modifier, onClick: () -> Unit) {
    val u = row.usage
    val context = LocalContext.current
    val primary = when (sort) {
        AppSort.BATTERY -> if (row.mwh > 0) Format.energy(row.mwh).toString() else "–"
        AppSort.SCREEN -> Format.duration(u.screenSeconds)
        AppSort.DATA -> Format.bytes(u.totalBytes).toString()
        AppSort.BACKGROUND -> if (u.serviceSeconds > 0) Format.duration(u.serviceSeconds) else Format.bytes(u.backgroundBytes).toString()
        AppSort.STORAGE -> Format.bytes(u.storageBytes).toString()
        AppSort.INTERRUPTIONS -> if (row.interruptions > 0) context.resources.getQuantityString(R.plurals.irq_times, row.interruptions, row.interruptions) else "–"
    }
    val secondary = listOfNotNull(
        u.screenSeconds.takeIf { it > 0 && sort != AppSort.SCREEN }?.let { context.getString(R.string.row_on_screen, Format.duration(it)) },
        u.totalBytes.takeIf { it > 0 && sort != AppSort.DATA }?.let { Format.bytes(it).toString() },
        u.serviceSeconds.takeIf { it > 60 && sort != AppSort.BACKGROUND }?.let { context.getString(R.string.row_background, Format.duration(it)) },
        u.storageBytes.takeIf { it > 0 && sort == AppSort.BATTERY }?.let { context.getString(R.string.row_storage, Format.bytes(it).toString()) },
    ).joinToString(" · ")
    Row(
        place.fillMaxWidth().tapRow(stringResource(R.string.a11y_open_details), onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(u.pkg, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(u.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                unusualBadge(context, row, sort)?.let {
                    Spacer(Modifier.width(6.dp))
                    Badge(it, Metric.Warn)
                }
            }
            if (secondary.isNotEmpty()) Note(secondary)
            if (share != null) {
                Spacer(Modifier.height(6.dp))
                Meter(share, sort.color, height = 4.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(primary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

/** The badge speaks for the value the list is sorted by, so "4× usual" always means the number next to it. */
private fun unusualBadge(context: Context, row: AppRow, sort: AppSort): String? {
    fun times(factor: Double?) = if (factor != null && factor < 20) context.getString(R.string.unusual_badge, Format.number(factor, 1)) else context.getString(R.string.bg_unusual)
    return when (sort) {
        AppSort.DATA -> row.unusualData?.let { times(it.factor) }
        AppSort.SCREEN -> row.unusualScreen?.let { times(it.factor) }
        else -> row.unusual?.let { times(it) }
    }
}

@Composable
private fun UnusualCard(text: String) {
    Card { Text(text, style = MaterialTheme.typography.bodyMedium) }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun AppDetail(row: AppRow, days: Int, onPro: () -> Unit, onSettings: () -> Unit = {}) {
    val u = row.usage
    val context = LocalContext.current
    Column(Modifier.sheetContent()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(u.pkg, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(u.label, style = MaterialTheme.typography.titleLarge)
                // "#system" is this app's own key for the shared-uid row, not a package name.
                if (!u.pkg.startsWith("#")) Note(u.pkg)
            }
        }
        Spacer(Modifier.height(14.dp))
        AppReportCard(u.pkg, u.label, onPro, onSettings)
        Spacer(Modifier.height(10.dp))
        row.unusual?.let {
            UnusualCard(stringResource(R.string.unusual_body, Format.number(it, 1), Format.energy(row.usualMwh ?: 0.0).toString()))
        }
        row.unusualData?.let {
            UnusualCard(FindingText.unusualData(context, it.today, u.mobileBytes.toDouble(), it.usual.median, it.usual.days))
        }
        row.unusualScreen?.let { UnusualCard(FindingText.unusualScreen(context, it.today, it.usual.median, it.usual.days)) }
        Text(
            if (days == 1) stringResource(R.string.range_today) else stringResource(R.string.range_7d),
            style = MaterialTheme.typography.titleSmall, color = LocalSurfaces.current.muted,
        )
        StatLine(stringResource(R.string.detail_battery), if (row.mwh > 0) Format.energy(row.mwh).toString() else "–", Metric.Energy)
        StatLine(stringResource(R.string.detail_screen), Format.duration(u.screenSeconds))
        StatLine(stringResource(R.string.detail_launches), u.launches.toString())
        StatLine(stringResource(R.string.detail_service), Format.duration(u.serviceSeconds))
        StatLine(stringResource(R.string.detail_wifi), Format.bytes(u.wifiBytes).toString(), Metric.Network)
        StatLine(stringResource(R.string.detail_mobile), Format.bytes(u.mobileBytes).toString(), Metric.Network)
        StatLine(stringResource(R.string.detail_background_data), Format.bytes(u.backgroundBytes).toString())
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.detail_storage_title), style = MaterialTheme.typography.titleSmall, color = LocalSurfaces.current.muted)
        StatLine(stringResource(R.string.detail_app), u.appBytes?.let { Format.bytes(it).toString() } ?: "–", Metric.Disk)
        StatLine(stringResource(R.string.detail_data), u.dataBytes?.let { Format.bytes(it).toString() } ?: "–", Metric.Disk)
        StatLine(stringResource(R.string.detail_cache), u.cacheBytes?.let { Format.bytes(it).toString() } ?: "–")
        if (u.lastUsedMillis > 0) {
            StatLine(
                stringResource(R.string.detail_last_used),
                android.text.format.DateUtils.getRelativeTimeSpanString(u.lastUsedMillis).toString(),
            )
        }
        val pro = rememberLoaded(u.pkg) { app.history.proReports(1, knownUnitScale(context)).firstOrNull() }
        pro?.forPackage(u.pkg)?.let { p ->
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.detail_pro_title, android.text.format.DateUtils.getRelativeTimeSpanString(pro.timeMillis).toString()),
                style = MaterialTheme.typography.titleSmall, color = LocalSurfaces.current.muted,
            )
            StatLine(stringResource(R.string.detail_pro_battery), Format.number(p.mah, 1) + " mAh", Metric.Energy)
            if (p.wakelockMs > 0) StatLine(stringResource(R.string.detail_pro_awake), Format.duration(p.wakelockMs / 1000))
            if (p.cpuMs > 0) StatLine(stringResource(R.string.detail_pro_cpu), Format.duration(p.cpuMs / 1000))
            p.pssBytes?.let { StatLine(stringResource(R.string.detail_pro_ram), Format.bytes(it).toString(), Metric.Memory) }
        }
        AppActionEffect(u.pkg)
        AppBackgroundSection(u.pkg)
        AppWakeupSection(u.pkg)
        AppExitSection(u.pkg)
        AppUpdateSection(u.pkg)
        AppHeatSection(u.pkg)
        AppSensorSection(u.pkg)
        AppScheduleSection(u.pkg)
        AppDetailCoverage(onPro)
        Spacer(Modifier.height(10.dp))
        Note(stringResource(R.string.method_foreground))
        if (!u.pkg.startsWith("#")) {
            Button(onClick = { Actions.appInfo(context, u.pkg) }, modifier = Modifier.padding(top = 12.dp).fillMaxWidth()) {
                Text(stringResource(R.string.detail_open_app_info))
            }
            Note(stringResource(R.string.detail_app_info_hint), Modifier.padding(top = 6.dp))
        }
    }
}
