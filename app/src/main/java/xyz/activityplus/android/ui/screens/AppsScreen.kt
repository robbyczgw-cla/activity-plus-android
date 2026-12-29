package xyz.activityplus.android.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.AppIcon
import xyz.activityplus.android.ui.FindingText
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.app
import xyz.activityplus.android.ui.components.Badge
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.LARGE_TEXT
import xyz.activityplus.android.ui.components.Meter
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.ScrollChips
import xyz.activityplus.android.ui.components.Segmented
import xyz.activityplus.android.ui.components.StatLine
import xyz.activityplus.android.ui.components.tapRow
import xyz.activityplus.android.ui.rememberLoaded
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.rememberUsageAccess
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.Metric

private const val PREVIEW_ROWS = 12
private const val FAVORITES = "favoriteApps"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(
    onPro: () -> Unit = {},
    onSettings: () -> Unit = {},
    initialSort: AppSort = AppSort.BATTERY,
) {
    if (!rememberUsageAccess()) {
        Screen(title = stringResource(R.string.tab_apps), subtitle = stringResource(R.string.apps_subtitle)) {
            item { UsageAccessCard() }
        }
        return
    }

    var days by rememberSaveable { mutableStateOf(1) }
    var sort by rememberSaveable { mutableStateOf(initialSort) }
    var query by rememberSaveable { mutableStateOf("") }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable(days, sort) { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val prefs = remember { app.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var favorites by remember { mutableStateOf(prefs.getStringSet(FAVORITES, null).orEmpty().toSet()) }

    // Package sizes are a snapshot. Avoid one storage and one install-time lookup per package
    // when opening this page. The detail sheet can fetch the size of just one app.
    val loaded = rememberLoadedResult(days) { loadApps(days, withStorage = false) }
    val data = loaded.valueOrNull
    val all = remember(data) { data?.appRows() }
    val sizes = if (sort == AppSort.STORAGE && all != null) {
        rememberLoadedResult(all) {
            all.map {
                coroutineContext.ensureActive()
                it.copy(usage = app.usage.withStorage(it.usage))
            }
        }
    } else null
    val source = if (sizes == null) all else sizes.valueOrNull
    val ranked = remember(source, sort) { source?.ranked(sort) }
    val only = favorites.takeIf { favoritesOnly }
    val matches = remember(ranked, query, only) { ranked?.matchingApps(sort, query, only) }
    val filtering = query.isNotBlank() || favoritesOnly
    val updatesLoaded = rememberAfterUpdates()
    val updates = updatesLoaded.valueOrNull

    Screen(title = stringResource(R.string.tab_apps), subtitle = sortHint(sort)) {
        item(fullWidth = true) {
            Column {
                AppSearch(query, { query = it }, favoritesOnly) { favoritesOnly = it }
                Spacer(Modifier.height(10.dp))
                Segmented(listOf(1, 7), days, { if (it == 1) stringResource(R.string.range_today) else stringResource(R.string.range_7d) }) { days = it }
                Spacer(Modifier.height(6.dp))
                ScrollChips(AppSort.entries, sort, { sortLabel(it) }) { sort = it }
            }
        }
        if (matches == null) {
            item { LoadNote(sizes ?: loaded) }
            return@Screen
        }
        if (matches.isEmpty()) {
            item(fullWidth = true) {
                val message = when {
                    query.isNotBlank() -> R.string.apps_no_matches
                    favoritesOnly -> R.string.apps_no_favorites
                    else -> R.string.apps_no_activity
                }
                Card { Note(stringResource(message)) }
            }
        }
        val listed = if (expanded || filtering) matches else matches.take(PREVIEW_ROWS)
        val most = matches.firstOrNull()?.value(sort) ?: 0.0
        rows(listed, key = { it.usage.pkg }) { row, place ->
            val share = row.value(sort)?.takeIf { it > 0 && most > 0 }?.let { it / most }
            AppRowView(row, sort, share, place, row.usage.pkg in favorites, query.isNotBlank()) {
                focus.clearFocus()
                selected = row.usage.pkg
            }
        }
        // Keep setup and reports reachable on phones with hundreds of apps. Searching always
        // covers the full list and suppresses unrelated cards, even in the collapsed view.
        if (filtering) return@Screen
        if (matches.size > PREVIEW_ROWS) item(fullWidth = true) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                Text(if (expanded) stringResource(R.string.apps_show_top, PREVIEW_ROWS) else stringResource(R.string.apps_show_all, matches.size))
            }
        }
        item { NewAppProbationCard(onOpenApp = { selected = it }, onPro = onPro) }
        updates?.let { u -> item { AfterUpdatesCard(u) { selected = it } } }
        if (updatesLoaded is Loaded.Failed) item {
            UnreadCard(updatesLoaded, stringResource(R.string.su_title), Metric.Warn, Icons.Outlined.SystemUpdate)
        }
        item { ProEntryCard(onPro) }
        item { CostPerHourCard() }
        data?.let { d -> item { InterruptersCard(d.interruptions, days, d.labels) } }
        item { Note(stringResource(R.string.method_apps), Modifier.padding(horizontal = 4.dp)) }
    }

    // Look up the selection independently of filters. Unstarring a favorite keeps its sheet open.
    val sel = selected?.let { pkg -> source?.find { it.usage.pkg == pkg } }
    if (sel != null) {
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = LocalSurfaces.current.card) {
            val pkg = sel.usage.pkg
            AppDetail(
                sel, days, onPro, onSettings = { selected = null; onSettings() },
                favorite = pkg in favorites,
                onFavorite = { checked ->
                    favorites = if (checked) favorites + pkg else favorites - pkg
                    prefs.edit().putStringSet(FAVORITES, favorites).apply()
                },
            )
        }
    }
}

@Composable
internal fun AppSearch(query: String, onQuery: (String) -> Unit, favoritesOnly: Boolean, onFilter: (Boolean) -> Unit) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query,
            onValueChange = { onQuery(it.take(160)) },
            modifier = Modifier.weight(1f),
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            label = { Text(stringResource(R.string.apps_search)) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else {
                {
                    IconButton(onClick = { onQuery(""); focus.clearFocus() }) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.apps_clear_search))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        FavoriteButton(favoritesOnly, stringResource(R.string.apps_favorites_only)) {
            focus.clearFocus()
            onFilter(it)
        }
    }
}

@Composable
private fun FavoriteButton(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    IconToggleButton(checked = checked, onCheckedChange = onChange) {
        Icon(if (checked) Icons.Filled.Star else Icons.Outlined.StarBorder, contentDescription = label)
    }
}

@Composable
private fun sortHint(sort: AppSort) = stringResource(
    when (sort) {
        AppSort.BATTERY -> R.string.apps_battery_hint
        AppSort.SCREEN -> R.string.apps_screen_hint
        AppSort.DATA -> R.string.apps_data_hint
        AppSort.MOBILE -> R.string.apps_mobile_hint
        AppSort.BACKGROUND_DATA -> R.string.apps_background_data_hint
        AppSort.BACKGROUND -> R.string.apps_service_hint
        AppSort.STORAGE -> R.string.apps_storage_hint
        AppSort.INTERRUPTIONS -> R.string.apps_interruptions_hint
    }
)

@Composable
private fun sortLabel(s: AppSort) = stringResource(
    when (s) {
        AppSort.BATTERY -> R.string.sort_battery
        AppSort.SCREEN -> R.string.sort_screen
        AppSort.DATA -> R.string.sort_data
        AppSort.MOBILE -> R.string.detail_mobile
        AppSort.BACKGROUND_DATA -> R.string.apps_background_data
        AppSort.BACKGROUND -> R.string.apps_service
        AppSort.STORAGE -> R.string.sort_storage
        AppSort.INTERRUPTIONS -> R.string.sort_interruptions
    }
)

private val AppSort.color get() = when (this) {
    AppSort.BATTERY, AppSort.BACKGROUND -> Metric.Energy
    AppSort.SCREEN -> Metric.Cpu
    AppSort.DATA, AppSort.MOBILE, AppSort.BACKGROUND_DATA -> Metric.Network
    AppSort.STORAGE -> Metric.Disk
    AppSort.INTERRUPTIONS -> Metric.Gpu
}

/** [share] is this row's value next to the largest in the list, null for no bar. */
@Composable
internal fun AppRowView(
    row: AppRow, sort: AppSort, share: Double?, place: Modifier,
    favorite: Boolean, showPackage: Boolean, onClick: () -> Unit,
) {
    val u = row.usage
    val context = LocalContext.current
    val primary = when (sort) {
        AppSort.BATTERY -> if (row.mwh > 0) Format.energy(row.mwh).toString() else "–"
        AppSort.SCREEN -> Format.duration(u.screenSeconds)
        AppSort.DATA -> Format.bytes(u.totalBytes).toString()
        AppSort.MOBILE -> Format.bytes(u.mobileBytes).toString()
        AppSort.BACKGROUND_DATA -> Format.bytes(u.backgroundBytes).toString()
        AppSort.BACKGROUND -> Format.duration(u.serviceSeconds)
        AppSort.STORAGE -> if (row.value(sort) != null) Format.bytes(u.storageBytes).toString() else "–"
        AppSort.INTERRUPTIONS -> if (row.interruptions > 0) context.resources.getQuantityString(R.plurals.irq_times, row.interruptions, row.interruptions) else "–"
    }
    val secondary = listOfNotNull(
        u.screenSeconds.takeIf { it > 0 && sort != AppSort.SCREEN }?.let { context.getString(R.string.row_on_screen, Format.duration(it)) },
        u.totalBytes.takeIf { it > 0 && sort != AppSort.DATA }?.let { context.getString(R.string.apps_data_total, Format.bytes(it).toString()) },
        u.serviceSeconds.takeIf { it > 60 && sort != AppSort.BACKGROUND }?.let { context.getString(R.string.row_background, Format.duration(it)) },
    ).joinToString(" · ")
    Row(
        place.fillMaxWidth().tapRow(stringResource(R.string.a11y_open_details), onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(u.pkg, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val stack = LocalDensity.current.fontScale >= LARGE_TEXT
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (favorite) {
                    Icon(Icons.Filled.Star, stringResource(R.string.apps_favorite), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                }
                Text(u.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (!stack) {
                    Spacer(Modifier.width(8.dp))
                    Text(primary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            if (stack) Text(primary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (showPackage && !u.pkg.startsWith("#")) Note(u.pkg)
            unusualBadge(context, row, sort)?.let { Badge(it, Metric.Warn) }
            if (secondary.isNotEmpty()) Note(secondary)
            if (share != null) {
                Spacer(Modifier.height(6.dp))
                Meter(share, sort.color, height = 4.dp)
            }
        }
    }
}

/** The badge speaks for the value the list is sorted by, so "4× usual" always means the number next to it. */
private fun unusualBadge(context: Context, row: AppRow, sort: AppSort): String? {
    fun times(factor: Double?) = if (factor != null && factor < 20) context.getString(R.string.unusual_badge, Format.number(factor, 1)) else context.getString(R.string.bg_unusual)
    return when (sort) {
        AppSort.DATA -> row.unusualData?.let { times(it.factor) }
        AppSort.SCREEN -> row.unusualScreen?.let { times(it.factor) }
        AppSort.BATTERY -> row.unusual?.let { times(it) }
        else -> null
    }
}

@Composable
private fun UnusualCard(text: String) {
    Card { Text(text, style = MaterialTheme.typography.bodyMedium) }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun AppDetail(
    row: AppRow, days: Int, onPro: () -> Unit, onSettings: () -> Unit,
    favorite: Boolean, onFavorite: (Boolean) -> Unit,
) {
    val u = row.usage
    val context = LocalContext.current
    Column(Modifier.sheetContent()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(u.pkg, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(u.label, style = MaterialTheme.typography.titleLarge)
                // "#system" is this app's own key for the shared-uid row, not a package name.
                if (!u.pkg.startsWith("#")) Note(u.pkg)
            }
            FavoriteButton(favorite, stringResource(R.string.apps_favorite), onFavorite)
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
        val size = rememberLoadedResult(u) { app.usage.withStorage(u) }
        val measured = size.valueOrNull
        if (measured == null) LoadNote(size) else {
            StatLine(stringResource(R.string.detail_app), measured.appBytes?.let { Format.bytes(it).toString() } ?: "–", Metric.Disk)
            StatLine(stringResource(R.string.detail_data), measured.dataBytes?.let { Format.bytes(it).toString() } ?: "–", Metric.Disk)
            StatLine(stringResource(R.string.detail_cache), measured.cacheBytes?.let { Format.bytes(it).toString() } ?: "–")
        }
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
