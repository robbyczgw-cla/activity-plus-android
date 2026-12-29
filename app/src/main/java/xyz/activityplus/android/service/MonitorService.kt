package xyz.activityplus.android.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.core.DrainTracker
import xyz.activityplus.android.data.ChargingStore
import xyz.activityplus.android.core.SampleDetail
import xyz.activityplus.android.core.SessionTracker
import xyz.activityplus.android.data.Settings
import xyz.activityplus.android.data.StatusItem
import xyz.activityplus.android.widget.WidgetUpdater
import xyz.activityplus.android.core.Snapshot
import xyz.activityplus.android.core.appLabel

/**
 * Keeps measuring while the app is closed: the status notification, one history row per minute,
 * battery drain per app, and alerts. Samples every few seconds with the screen on and once a
 * minute with it off (and not at all while the phone sleeps).
 */
class MonitorService : Service() {
    private val app get() = ActivityPlusApp.instance
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val drain = DrainTracker()
    private val sessions = SessionTracker()
    private lateinit var alerts: AlertEngine
    private lateinit var weekly: WeeklyNotifier
    private lateinit var checkIns: CheckInNotifier
    private lateinit var chargeAlarm: ChargeAlarm
    private lateinit var chargeHealth: ChargeHealthRecorder
    private lateinit var chargeLive: ChargeLiveUpdate
    private val labels = HashMap<String, String>()
    private val background by lazy { BackgroundSampler(this, scope) }
    private val night by lazy { NightRecorder(this, scope) }
    private val updates by lazy { UpdateRecorder(this, scope) }
    private val thermal by lazy { ThermalRecorder(this, scope) }

    private var minuteStart = 0L
    private var powerSum = 0.0
    private var powerCount = 0
    private var lastPrune = 0L
    @Volatile private var lastWidgets = 0L
    @Volatile private var screenOn = true
    @Volatile private var lastShown: StatusNotification.Content? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val b = app.monitor.latest.value?.battery
            val now = System.currentTimeMillis()
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    if (b != null) drain.onScreenOff(now, b.chargeMah, b.levelFraction, b.voltageV, !b.plugged)
                    register()
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    lastWidgets = 0L
                    lastShown = null
                    // A fresh reading: the last one is from before the phone slept.
                    scope.launch {
                        val fresh = app.monitor.batteryNow()
                        if (fresh != null) {
                            drain.onScreenOn(
                                now, fresh.chargeMah, fresh.levelFraction, fresh.voltageV, !fresh.plugged,
                                fresh.estimatedFullMah ?: fresh.designMah,
                            )
                        }
                    }
                    register()
                }
                Intent.ACTION_POWER_CONNECTED -> drain.onPowerChanged()
                Intent.ACTION_POWER_DISCONNECTED -> {
                    drain.onPowerChanged()
                    chargeLive.cancel() // do not wait for the next sample, which may be a minute away
                }
            }
            background.onBroadcast(intent.action, now)
            WakeupSampler.onBroadcast(this@MonitorService, scope, intent.action, now)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val n = StatusNotification.build(this, null)
        // A sticky restart in the background on Android 12+ may be refused by the OS.
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(StatusNotification.ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(StatusNotification.ID, n)
            }
        }.onFailure { Log.w("MonitorService", "startForeground refused", it) }.isSuccess
        if (!started) {
            stopSelf()
            return
        }
        alerts = AlertEngine(this, app.prefs)
        weekly = WeeklyNotifier(this, app.prefs, scope)
        checkIns = CheckInNotifier(this, app.prefs, alerts, scope)
        chargeAlarm = ChargeAlarm(this, alerts)
        chargeHealth = ChargeHealthRecorder(ChargingStore.get(this))
        chargeLive = ChargeLiveUpdate(this)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        })
        screenOn = getSystemService(android.os.PowerManager::class.java).isInteractive
        // Screen-off spans and Doze changes for the night check; its own receiver, as Doze needs one registered here.
        night.start()
        // App updates for "Since the update"; replaced packages reach only receivers registered at runtime.
        updates.start()
        thermal.start() // throttling log: Android's thermal status changes with the app on screen
        register()
        scope.launch {
            // Resume before processing samples so the tracker cannot race its initialization.
            runCatching {
                app.history.sessions(1).firstOrNull()?.let { last ->
                    val plugged = app.monitor.batteryNow()?.plugged
                    if (last.charging == plugged && System.currentTimeMillis() - last.endMillis < 6 * 3_600_000L) sessions.resume(last)
                }
            }
            app.monitor.latest.filterNotNull().collect { onSample(it) }
        }
        scope.launch { app.prefs.settings.collect { register() } }
    }

    private fun register() {
        val interval = if (screenOn) app.prefs.current.intervalSeconds * 1000L else 60_000L
        app.monitor.register(CLIENT, interval) { now ->
            recordingDetail(app.prefs.current, widgetsDue = now - lastWidgets >= WIDGET_INTERVAL)
        }
    }

    private fun onSample(s: Snapshot) {
        val settings = app.prefs.current
        if (!settings.live) return
        val fgLabel = s.foregroundPackage?.let { label(it) }
        if (s.screenOn) {
            // Only when something on it changed; the screen coming on posts again (the text may have moved on meanwhile).
            val shown = StatusNotification.signature(s, settings, fgLabel)
            if (shown != lastShown) {
                lastShown = shown
                getSystemService(android.app.NotificationManager::class.java)
                    .notify(StatusNotification.ID, StatusNotification.build(this, shown))
            }
        }
        drain.onTick(s.timeMillis, s.screenOn, !s.battery.plugged, s.battery.powerMw, s.foregroundPackage)
        chargeHealth.onSample(s)
        sessions.onSample(s.timeMillis, s.battery.plugged, s.battery.levelFraction, s.battery.powerMw, s.screenOn, s.battery.temperatureC)
            ?.let { finished ->
                runCatching { app.history.saveSession(finished) }
                chargeHealth.onSessionEnd(finished)
            }
        if (settings.alerts) alerts.check(s, fgLabel)
        weekly.check(s.timeMillis)
        checkIns.check(s.timeMillis, s.screenOn)
        chargeLive.onSample(s, settings)
        chargeAlarm.check(s, settings) // follows settings.alerts itself, but keeps its session state either way
        background.onTick(s.timeMillis, s.battery.plugged)
        StorageGrowthRecorder.onTick(this, scope, s.timeMillis)
        WakeupSampler.onTick(this, scope, s.timeMillis, s.battery.plugged)
        ExitLogSampler.onTick(this, scope, s.timeMillis)
        SelfCostSampler.onTick(this, scope, s.timeMillis, s.battery.plugged)
        PowerRailSampler.onTick(this, scope, s.timeMillis)
        updates.onTick(s.timeMillis)
        thermal.onSample(s)
        SensorLogSampler.onTick(this, scope, s.timeMillis)
        // Widgets every 30 s while someone can see them; launchers ignore faster updates anyway.
        if (s.screenOn && s.timeMillis - lastWidgets >= WIDGET_INTERVAL) {
            lastWidgets = s.timeMillis
            runCatching { if (WidgetUpdater.hasWidgets(this)) WidgetUpdater.updateAll(this, s) }
        }

        s.battery.powerMw?.let { powerSum += it; powerCount++ }
        val minute = s.timeMillis / 60_000
        if (minute != minuteStart) {
            minuteStart = minute
            val avg = if (powerCount > 0) powerSum / powerCount else null
            powerSum = 0.0; powerCount = 0
            val measured = drain.drainByDay()
            runCatching { app.history.saveMinute(s, avg, sessions.current, measured) }
                .onFailure { drain.restore(measured) }
            if (s.timeMillis - lastPrune > 3_600_000) {
                runCatching { app.history.prune(s.timeMillis) }
                lastPrune = s.timeMillis
            }
        }
    }

    private fun label(pkg: String): String = labels.getOrPut(pkg) { appLabel(pkg) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        // Cancel the sample loop before tearing down listeners and notifications so an in-flight
        // sample cannot re-post the status notification or hit a stopped recorder.
        scope.cancel()
        app.monitor.unregister(CLIENT)
        // Guarded although onCreate registered it: a throw here would skip the rest of the teardown.
        runCatching { unregisterReceiver(receiver) }
        night.stop()
        updates.stop()
        thermal.stop()
        if (::chargeLive.isInitialized) chargeLive.cancel()
        runCatching { getSystemService(android.app.NotificationManager::class.java).cancel(StatusNotification.ID) }
        // Keep what was measured since the last full minute.
        val measured = drain.drainByDay()
        // This final write must survive cancellation of the service scope.
        if (measured.isNotEmpty()) CoroutineScope(Dispatchers.IO).launch {
            runCatching { for ((day, values) in measured) app.history.addEnergy(day, values) }
        }
        super.onDestroy()
    }

    companion object {
        private const val CLIENT = "service"
        private const val WIDGET_INTERVAL = 30_000L

        /**
         * Android refuses a foreground service started from the background (12 and later), and some vendors
         * refuse it after a restart too. Then nothing measures until the app is opened, which starts it again;
         * caught here so no caller can crash on it.
         */
        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, MonitorService::class.java)) }
                .onFailure { Log.w("MonitorService", "start refused", it) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
        }
    }
}

/** Minute samples always refresh the clocks. Between them only a visible clock needs new readings. */
internal fun recordingDetail(settings: Settings, widgetsDue: Boolean): SampleDetail =
    if (widgetsDue || settings.iconItem == StatusItem.CLOCK || StatusItem.CLOCK in settings.items) {
        SampleDetail.CLOCKS
    } else SampleDetail.LIVE
