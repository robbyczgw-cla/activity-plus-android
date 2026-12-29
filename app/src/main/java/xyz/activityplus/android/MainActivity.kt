package xyz.activityplus.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.core.WindowLayout
import xyz.activityplus.android.service.MonitorService
import xyz.activityplus.android.ui.components.NavLabel
import xyz.activityplus.android.ui.rememberSettings
import xyz.activityplus.android.ui.screens.AppsScreen
import xyz.activityplus.android.ui.screens.AppSort
import xyz.activityplus.android.ui.screens.HistoryMetric
import xyz.activityplus.android.ui.screens.BatteryScreen
import xyz.activityplus.android.ui.screens.DiagnosisScreen
import xyz.activityplus.android.ui.screens.HardwareScreen
import xyz.activityplus.android.ui.screens.HistoryScreen
import xyz.activityplus.android.ui.screens.MediaScreen
import xyz.activityplus.android.ui.screens.OnboardingScreen
import xyz.activityplus.android.ui.screens.OverviewScreen
import xyz.activityplus.android.ui.screens.SelfTestScreen
import xyz.activityplus.android.ui.screens.ProScreen
import xyz.activityplus.android.ui.screens.GrantSetupScreen
import xyz.activityplus.android.ui.screens.SensorLogScreen
import xyz.activityplus.android.ui.screens.SettingsScreen
import xyz.activityplus.android.ui.screens.StorageScreen
import xyz.activityplus.android.ui.screens.WeeklyReportScreen
import xyz.activityplus.android.ui.theme.ActivityPlusTheme
import xyz.activityplus.android.ui.theme.LocalSurfaces

/** DIAGNOSIS, PRO, GRANT_SETUP, SELFTEST, WEEKLY, STORAGE, MEDIA and SENSORS have no tab of their own; the other screens and the settings open them. */
enum class Tab { OVERVIEW, APPS, BATTERY, HISTORY, HARDWARE, DIAGNOSIS, PRO, GRANT_SETUP, SELFTEST, WEEKLY, STORAGE, MEDIA, SENSORS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Extras for screenshot runs: adb shell am start -n .../.MainActivity -e tab APPS [--ez settings true]
        val startTab = tabOf(intent) ?: Tab.OVERVIEW
        val startSettings = intent.getBooleanExtra("settings", false)
        setContent {
            ActivityPlusTheme {
                val settings = rememberSettings()
                // Surface, not a plain Box: it also sets the content color, so text outside the
                // Scaffold (onboarding, settings) is light in dark mode.
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (!settings.onboarded) {
                        OnboardingScreen(
                            onRequestNotifications = ::requestNotifications,
                            onDone = {
                                app.prefs.update { it.copy(onboarded = true) }
                                if (app.prefs.current.live) MonitorService.start(this@MainActivity)
                            },
                        )
                    } else {
                        Main(startTab, startSettings, requestedTab) { requestedTab = null }
                    }
                }
            }
        }
        if (app.prefs.current.onboarded && app.prefs.current.live) MonitorService.start(this)
    }

    private val app get() = ActivityPlusApp.instance

    // A notification tapped while the app is open (singleTask) arrives here, not in onCreate.
    private var requestedTab by mutableStateOf<Tab?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedTab = tabOf(intent)
    }

    private fun tabOf(intent: Intent): Tab? = intent.getStringExtra("tab")?.let { n -> Tab.entries.find { it.name == n } }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }
}

@Composable
private fun Main(startTab: Tab, startSettings: Boolean, requestedTab: Tab?, onRequestHandled: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var showSettings by rememberSaveable { mutableStateOf(startSettings) }
    // Retain small UI state (scroll position, search, filters) without keeping off-screen
    // samplers and loaders alive. Explicit shortcuts always start at the requested destination.
    val pages = rememberSaveableStateHolder()
    var jumpTo by rememberSaveable { mutableStateOf<String?>(null) }
    // Back stack of previous places ("SETTINGS" or a Tab name) so Back returns where the user came from.
    var history by rememberSaveable { mutableStateOf(emptyList<String>()) }

    fun pushCurrent() {
        val current = if (showSettings) "SETTINGS" else tab.name
        history = (history.filterNot { it == current } + current).takeLast(8)
    }

    fun openTab(target: Tab) {
        if (!showSettings && target == tab) return
        pushCurrent()
        jumpTo = null
        pages.removeState(target.name)
        tab = target
        showSettings = false
    }

    fun openSettings() {
        if (showSettings) return
        pushCurrent()
        jumpTo = null
        pages.removeState("SETTINGS")
        showSettings = true
    }

    fun openTool(target: Tab?, key: String) {
        if (target == null) openSettings() else openTab(target)
        jumpTo = key
    }

    fun selectTopTab(target: Tab) {
        jumpTo = null
        history = emptyList()
        tab = target
        showSettings = false
    }

    fun goBack() {
        jumpTo = null
        val prev = history.lastOrNull()
        if (prev != null) {
            history = history.dropLast(1)
            if (prev == "SETTINGS") {
                showSettings = true
            } else {
                showSettings = false
                tab = Tab.entries.find { it.name == prev } ?: Tab.OVERVIEW
            }
            return
        }
        if (showSettings) {
            showSettings = false
        } else {
            tab = when (tab) {
                Tab.MEDIA -> Tab.STORAGE
                Tab.GRANT_SETUP -> Tab.PRO
                else -> Tab.OVERVIEW
            }
        }
    }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            history = emptyList()
            pages.removeState(requestedTab.name)
            jumpTo = null
            tab = requestedTab
            showSettings = false
            onRequestHandled()
        }
    }
    BackHandler(enabled = showSettings || history.isNotEmpty() || tab != Tab.OVERVIEW) { goBack() }

    if (showSettings) {
        pages.SaveableStateProvider("SETTINGS") {
            SettingsScreen(
                onBack = { goBack() },
                onWeekly = { openTab(Tab.WEEKLY) },
                onGrantSetup = { openTab(Tab.GRANT_SETUP) },
                onSelfTest = { openTab(Tab.SELFTEST) },
                jumpTo = jumpTo,
            )
        }
        return
    }
    val surfaces = LocalSurfaces.current
    val items = listOf(
        Triple(Tab.OVERVIEW, Icons.Outlined.Dashboard, R.string.tab_overview),
        Triple(Tab.APPS, Icons.Outlined.Apps, R.string.tab_apps),
        Triple(Tab.BATTERY, Icons.Outlined.BatteryChargingFull, R.string.tab_battery),
        Triple(Tab.HISTORY, Icons.Outlined.History, R.string.tab_history),
        Triple(Tab.HARDWARE, Icons.Outlined.DeveloperBoard, R.string.tab_hardware),
    )
    val content: @Composable () -> Unit = {
        pages.SaveableStateProvider(tab.name) {
            when (tab) {
                Tab.OVERVIEW -> OverviewScreen(onOpen = ::openTab, onSettings = ::openSettings, onTool = ::openTool)
                Tab.APPS -> AppsScreen(
                    onPro = { openTab(Tab.PRO) }, onSettings = ::openSettings,
                    initialSort = AppSort.entries.find { it.name == jumpTo } ?: AppSort.BATTERY,
                )
                Tab.BATTERY -> BatteryScreen(
                    onPro = { openTab(Tab.PRO) }, onSelfCost = { openTool(null, "own") },
                    onOpen = ::openTab, jumpTo = jumpTo,
                )
                Tab.HISTORY -> HistoryScreen(
                    onPro = { openTab(Tab.PRO) },
                    initialMetric = HistoryMetric.entries.find { it.name == jumpTo } ?: HistoryMetric.POWER,
                )
                Tab.HARDWARE -> HardwareScreen(onOpen = ::openTab, jumpTo = jumpTo)
                Tab.DIAGNOSIS -> DiagnosisScreen(onOpen = ::openTab)
                Tab.PRO -> ProScreen(onGrantSetup = { openTab(Tab.GRANT_SETUP) }, onSelfTest = { openTab(Tab.SELFTEST) })
                Tab.GRANT_SETUP -> GrantSetupScreen()
                Tab.SELFTEST -> SelfTestScreen()
                Tab.STORAGE -> StorageScreen(jumpTo = jumpTo)
                Tab.WEEKLY -> WeeklyReportScreen()
                Tab.MEDIA -> MediaScreen()
                Tab.SENSORS -> SensorLogScreen(onPro = { openTab(Tab.PRO) })
            }
        }
    }

    if (WindowLayout.useRail(LocalConfiguration.current.screenWidthDp.toFloat())) {
        // Landscape, tablets, foldables: the bar moves to the left edge, where the thumbs are and
        // where it takes no height from a screen that has little of it.
        val sides = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        Row(Modifier.fillMaxSize()) {
            NavigationRail(containerColor = surfaces.card, windowInsets = sides.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)) {
                // Scrolls: five items are taller than a phone held sideways.
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    items.forEach { (t, icon, label) ->
                        NavigationRailItem(
                            selected = tab == t,
                            onClick = { selectTopTab(t) },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(stringResource(label), maxLines = 1) },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        )
                    }
                }
            }
            // The rail already keeps clear of the system bar and cutout on its side; the pages pad the rest.
            Box(Modifier.weight(1f).fillMaxHeight().consumeWindowInsets(sides.only(WindowInsetsSides.Start))) { content() }
        }
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = surfaces.card) {
                items.forEach { (t, icon, label) ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { selectTopTab(t) },
                        icon = { Icon(icon, contentDescription = null) },
                        label = { NavLabel(stringResource(label)) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        // Consumed, so the pages do not pad the status bar a second time (Scaffold already left room for it).
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) { content() }
    }
}
