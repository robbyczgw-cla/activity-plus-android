package xyz.activityplus.android.ui.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import xyz.activityplus.android.R
import xyz.activityplus.android.Tab as AppTab
import xyz.activityplus.android.core.Glance.CardId
import xyz.activityplus.android.ui.components.Chevron
import xyz.activityplus.android.ui.components.IconTile
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.RowShape
import xyz.activityplus.android.ui.components.SectionTitle
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.Metric
import java.text.Normalizer
import java.util.Locale

private val accents = Regex("[\u0300-\u036f]+")
private val separators = Regex("[^\\p{L}\\p{N}\\p{M}]+")
private fun String.folded() = Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFKD)
    .replace(accents, "").replace("ß", "ss").replace(separators, " ").trim()

/** Localized once when the finder opens. No private app names or usage history enter this index. */
internal class Tool(
    val title: String, val caption: String, val page: AppTab?, val anchor: String?,
    val icon: ImageVector, val color: Color, aliases: String,
) {
    private val name = title.folded()
    private val keywords = aliases.folded()
    private val place = caption.folded()

    fun score(query: String, words: List<String>): Int {
        if (query == name) return 1000
        var points = 0
        for (word in words) {
            points += when {
                name.startsWith(word) -> 5
                word in name -> 4
                word in keywords -> 3
                word in place -> 1
                else -> return 0
            }
        }
        return points
    }
}

internal fun List<Tool>.matching(query: String): List<Tool> {
    if (query.isBlank()) return this
    val normalized = query.folded()
    if (normalized.isEmpty()) return emptyList()
    val words = normalized.split(" ").distinct()
    return mapNotNull { tool -> tool.score(normalized, words).takeIf { it > 0 }?.let { tool to it } }
        .sortedByDescending { it.second }.map { it.first }
}

private const val QUICK_COUNT = 6

internal fun toolIndex(context: Context): List<Tool> = buildList {
    fun tool(
        title: Int, caption: Int, page: AppTab?, icon: ImageVector, color: Color,
        anchor: String? = null, vararg keywords: Int,
    ) {
        add(Tool(context.getString(title), context.getString(caption), page, anchor, icon, color,
            keywords.joinToString(" ") { context.getString(it) }))
    }
    fun battery(id: CardId, title: Int, icon: ImageVector, vararg keywords: Int) =
        tool(title, R.string.tab_battery, AppTab.BATTERY, icon, Metric.Energy, id.key, *keywords)
    fun setting(anchor: String, title: Int, icon: ImageVector, vararg keywords: Int) =
        tool(title, R.string.settings, null, icon, Metric.Memory, anchor, *keywords)
    fun storage(anchor: String, title: Int, icon: ImageVector) =
        tool(title, R.string.storage_title, AppTab.STORAGE, icon, Metric.Disk, anchor)
    with(Icons.Outlined) {
        // Put six common questions first, even before typing.
        tool(R.string.diag_title, R.string.diag_subtitle, AppTab.DIAGNOSIS, Insights, Metric.Cpu, null, R.string.finder_slow)
        battery(CardId.FORECAST, R.string.planner_title, Schedule, R.string.finder_plan, R.string.fc_title)
        tool(R.string.storage_title, R.string.storage_subtitle, AppTab.STORAGE, SdStorage, Metric.Disk, null, R.string.finder_storage)
        battery(CardId.NIGHT, R.string.bg_night_title, Bedtime, R.string.finder_night)
        tool(R.string.th_title, R.string.tab_hardware, AppTab.HARDWARE, DeviceThermostat, Metric.Heat, "heat", R.string.finder_heat)
        battery(CardId.CHARGER_TEST, R.string.chg_test_title, ElectricalServices, R.string.finder_charge)

        tool(R.string.tab_apps, R.string.apps_subtitle, AppTab.APPS, Apps, Metric.Cpu, null,
            R.string.ar_title, R.string.prob_title, R.string.apps_favorite)
        tool(R.string.sort_screen, R.string.tab_apps, AppTab.APPS, PhoneAndroid, Metric.Cpu, AppSort.SCREEN.name)
        tool(R.string.sort_data, R.string.tab_apps, AppTab.APPS, BarChart, Metric.Network, AppSort.DATA.name, R.string.finder_data)
        tool(R.string.detail_mobile, R.string.tab_apps, AppTab.APPS, SignalCellularAlt, Metric.Network, AppSort.MOBILE.name)
        tool(R.string.apps_background_data, R.string.tab_apps, AppTab.APPS, BarChart, Metric.Network, AppSort.BACKGROUND_DATA.name)
        tool(R.string.apps_service, R.string.tab_apps, AppTab.APPS, Schedule, Metric.Energy, AppSort.BACKGROUND.name)
        tool(R.string.irq_title, R.string.tab_apps, AppTab.APPS, Notifications, Metric.Gpu, AppSort.INTERRUPTIONS.name,
            R.string.finder_irq, R.string.sort_interruptions)
        tool(R.string.tab_history, R.string.history_subtitle, AppTab.HISTORY, History, Metric.Network, null, R.string.hev_title)
        tool(R.string.weekly_title, R.string.glance_weekly_caption, AppTab.WEEKLY, CalendarMonth, Metric.Cpu)
        tool(R.string.sl_title, R.string.sl_subtitle, AppTab.SENSORS, Sensors, Metric.Gpu, null, R.string.finder_sensors)
        tool(R.string.media_title, R.string.media_subtitle, AppTab.MEDIA, PhotoLibrary, Metric.Disk, null, R.string.finder_media)
        storage("caches", R.string.storageapps_cache_title, Folder)
        storage("growth", R.string.sgrowth_title, BarChart)
        storage("unused", R.string.storageapps_unused_title, Apps)
        storage("speed", R.string.speed_title, Speed)

        battery(CardId.LIVE, R.string.tab_battery, BatteryChargingFull, R.string.battery_voltage, R.string.battery_current)
        battery(CardId.DRAIN, R.string.drain_today, Insights, R.string.finder_battery)
        battery(CardId.HEALTH, R.string.health_title, HealthAndSafety, R.string.finder_health)
        battery(CardId.PASSPORT, R.string.passport_title, Badge)
        battery(CardId.WAKEUP, R.string.wk_title, Alarm, R.string.finder_wake)
        battery(CardId.HABITS, R.string.habits_title, BatteryChargingFull, R.string.habits_age_title)
        battery(CardId.SESSIONS, R.string.sessions_title, History)
        battery(CardId.POWER_RAIL, R.string.power_title, ElectricBolt)
        battery(CardId.SCHEDULE, R.string.sc_title, Event, R.string.sc_jobs_title)
        battery(CardId.BACKGROUND, R.string.bg_today_title, BatteryStd, R.string.bg_detail_title)
        battery(CardId.EXITS, R.string.exits_title, ErrorOutline)
        battery(CardId.EXEMPT, R.string.idle_title, BatterySaver)
        battery(CardId.OS_UPDATE, R.string.osu_title, SystemUpdate)
        battery(CardId.SYSTEM_UNPACK, R.string.sysunpack_title, Settings)

        tool(R.string.hw_cpu, R.string.tab_hardware, AppTab.HARDWARE, DeveloperBoard, Metric.Cpu, "cpu", R.string.hw_gpu, R.string.finder_chip)
        tool(R.string.hw_ram, R.string.tab_hardware, AppTab.HARDWARE, Memory, Metric.Memory, "ram", R.string.card_memory)
        tool(R.string.card_network, R.string.tab_hardware, AppTab.HARDWARE, Language, Metric.Network, "networkhw", R.string.finder_network)
        tool(R.string.pro_title, R.string.pro_subtitle, AppTab.PRO, Science, Metric.Cpu, null, R.string.pro_cpu_title, R.string.pro_memory_title)
        tool(R.string.setup_open, R.string.pro_subtitle, AppTab.GRANT_SETUP, Key, Metric.Cpu, null,
            R.string.finder_permissions, R.string.setup_start_title)
        tool(R.string.selftest_title, R.string.selftest_intro, AppTab.SELFTEST, Icons.AutoMirrored.Outlined.FactCheck, Metric.Cpu)

        setting("charging", R.string.chg_set_limit, Notifications, R.string.finder_alarms, R.string.cl_set_title)
        setting("statusbar", R.string.set_statusbar, PhoneAndroid, R.string.set_live, R.string.set_icon_item)
        setting("notification", R.string.set_items, Notifications, R.string.set_colors)
        setting("general", R.string.set_general, Tune, R.string.set_interval, R.string.set_fahrenheit)
        setting("general", R.string.set_language, Language)
        setting("general", R.string.set_alerts, Notifications)
        setting("cards", R.string.glance_set_section, Dashboard)
        setting("own", R.string.own_title, Insights)
        setting("export", R.string.export_title, SaveAlt, R.string.finder_export)
        setting("export", R.string.import_title, Folder)
        setting("export", R.string.share_settings_title, Share, R.string.share_action)
        setting("delete", R.string.set_clear_history, DeleteOutline)
        setting("privacy", R.string.finder_privacy, PrivacyTip, R.string.privacy_title)
    }
}

@Composable
fun ToolFinder(
    onOpen: (AppTab) -> Unit, onSettings: () -> Unit, onDismiss: () -> Unit,
    onTool: ((AppTab?, String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val tools = remember(context, LocalConfiguration.current) { toolIndex(context) }
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, tools) { tools.matching(query) }
    fun choose(tool: Tool) {
        onDismiss()
        when {
            tool.anchor != null && onTool != null -> onTool(tool.page, tool.anchor)
            tool.page == null -> onSettings()
            else -> onOpen(tool.page)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = LocalFocusManager.current
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(end = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.take(128) }, modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.find_tools)) },
                        placeholder = { Text(stringResource(R.string.finder_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, stringResource(R.string.finder_clear))
                            } else Icon(Icons.Outlined.Search, null)
                        },
                        singleLine = true, shape = RowShape, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (results.size == 1) choose(results.first()) else focus.clearFocus()
                        }),
                    )
                }
                // A new query starts at its first result, even after scrolling far into the catalog.
                key(query) {
                    LazyColumn(
                        Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (results.isEmpty()) item {
                            Column {
                                Note(stringResource(R.string.finder_none))
                                TextButton(onClick = { query = "" }) { Text(stringResource(R.string.finder_clear)) }
                            }
                        }
                        if (query.isBlank()) {
                            item { SectionTitle(stringResource(R.string.finder_quick)) }
                            items(results.take(QUICK_COUNT)) { ToolRow(it, ::choose) }
                            item { SectionTitle(stringResource(R.string.finder_browse)) }
                            items(results.drop(QUICK_COUNT)) { ToolRow(it, ::choose) }
                        } else {
                            items(results) { ToolRow(it, ::choose) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolRow(tool: Tool, choose: (Tool) -> Unit) {
    Surface(shape = RowShape, color = LocalSurfaces.current.card) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button) { choose(tool) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconTile(tool.icon, tool.color)
            Column(Modifier.weight(1f)) {
                Text(tool.title, style = MaterialTheme.typography.titleMedium)
                Note(tool.caption)
            }
            Chevron()
        }
    }
}
