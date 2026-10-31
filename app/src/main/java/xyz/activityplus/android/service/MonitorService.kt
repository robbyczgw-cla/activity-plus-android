package xyz.activityplus.android.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.DrainTracker
import xyz.activityplus.android.data.ChargingStore
import xyz.activityplus.android.core.SessionTracker
import xyz.activityplus.android.widget.WidgetUpdater
import xyz.activityplus.android.core.Snapshot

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
    private var lastWidgets = 0L
    private var screenOn = true
    @Volatile private var lastShown: String? = null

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
                        val fresh = runCatching { app.monitor.batteryNow() }.getOrNull()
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
        val n = StatusNotification.build(this, null, app.prefs.current, null)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(StatusNotification.ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(StatusNotification.ID, n)
        }
        alerts = AlertEngine(this, app.prefs)
        weekly = WeeklyNotifier(this, app.prefs, scope)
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
                    val plugged = app.monitor.batteryNow().plugged
                    if (last.charging == plugged && System.currentTimeMillis() - last.endMillis < 6 * 3_600_000L) sessions.resume(last)
                }
            }
            app.monitor.latest.filterNotNull().collect { onSample(it) }
        }
        scope.launch { app.prefs.settings.collect { register() } }
    }

    private fun register() {
        val interval = if (screenOn) app.prefs.current.intervalSeconds * 1000L else 60_000L
        app.monitor.register(CLIENT, interval)
    }

    private fun onSample(s: Snapshot) {
        val settings = app.prefs.current
        val fgLabel = s.foregroundPackage?.let { label(it) }
        if (s.screenOn) {
            // Only when something on it changed; the screen coming on posts again (the text may have moved on meanwhile).
            val shown = StatusNotification.signature(s, settings, fgLabel)
            if (shown != lastShown) {
                lastShown = shown
                getSystemService(android.app.NotificationManager::class.java)
                    .notify(StatusNotification.ID, StatusNotification.build(this, s, settings, fgLabel))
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
        checkDataPlan(s.timeMillis)
        weekly.check(s.timeMillis)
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
        if (s.screenOn && s.timeMillis - lastWidgets >= 30_000) {
            lastWidgets = s.timeMillis
            runCatching { if (WidgetUpdater.hasWidgets(this)) WidgetUpdater.updateAll(this, s) }
        }

        s.battery.powerMw?.let { powerSum += it; powerCount++ }
        val minute = s.timeMillis / 60_000
        if (minute != minuteStart) {
            minuteStart = minute
            val avg = if (powerCount > 0) powerSum / powerCount else null
            powerSum = 0.0; powerCount = 0
            runCatching {
                app.history.insert(s, avg)
                sessions.current?.let { app.history.saveSession(it) }
                val measured = drain.drainByDay()
                for ((day, values) in measured) app.history.addEnergy(day, values)
                if (s.timeMillis - lastPrune > 3_600_000) {
                    app.history.prune(s.timeMillis)
                    lastPrune = s.timeMillis
                }
            }
        }
    }

    private fun checkDataPlan(now: Long) {
        val settings = app.prefs.current
        if (!settings.alerts || !settings.dataPlanEnabled) return
        val since = app.prefs.lastAlert("dataPlan.check").takeIf { it > 0 }?.let { now - it }
        if (since != null && since < 3_600_000L) return
        if (!HeavyWork.mayRun(this, since, 3_600_000L)) return
        app.prefs.setLastAlert("dataPlan.check", now)
        if (!xyz.activityplus.android.core.ForegroundTracker.hasUsageAccess(this)) return
        val reader = xyz.activityplus.android.core.DataPlanReader(this)
        if (reader.noSim()) return
        val date = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
        val cycle = xyz.activityplus.android.core.DataPlan.cycle(date, settings.dataPlanDay)
        val start = cycle.start.toInstant().toEpochMilli()
        val used = reader.total(start, now) ?: return
        val limit = settings.dataPlanGb.toDouble() * 1_000_000_000
        fun alert(key: String, title: Int) {
            if (app.prefs.lastAlert(key) < start) alerts.notify(key, now, 0, getString(title), getString(R.string.dp_alert_body, Format.bytes(used).toString(), Format.bytes(limit.toLong()).toString()))
        }
        // One message: past the limit, the warning before it has nothing to add.
        if (used >= limit) alert("dataPlan.limit", R.string.dp_alert_limit)
        else if (used >= limit * settings.dataPlanWarn / 100) alert("dataPlan.warning", R.string.dp_alert_warn)
    }

    private fun label(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }
            .getOrDefault(pkg)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        night.stop()
        updates.stop()
        thermal.stop()
        app.monitor.unregister(CLIENT)
        chargeLive.cancel()
        // Keep what was measured since the last full minute.
        val measured = drain.drainByDay()
        // This final write must survive cancellation of the service scope.
        if (measured.isNotEmpty()) CoroutineScope(Dispatchers.IO).launch {
            runCatching { for ((day, values) in measured) app.history.addEnergy(day, values) }
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CLIENT = "service"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, MonitorService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
        }
    }
}
