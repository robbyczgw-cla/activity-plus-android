package xyz.activityplus.android.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import xyz.activityplus.android.core.Diagnosis
import xyz.activityplus.android.pro.ProShell

/** Deep links into the system screens that actually fix things. */
object Actions {
    fun open(context: Context, fix: Diagnosis.Fix, pkg: String? = null) {
        when (fix) {
            Diagnosis.Fix.STORAGE_SETTINGS -> launch(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            Diagnosis.Fix.APP_INFO -> if (pkg != null) appInfo(context, pkg)
            Diagnosis.Fix.BATTERY_SAVER -> launch(context, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            Diagnosis.Fix.BATTERY_USAGE -> launch(context, Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            Diagnosis.Fix.DEVELOPER_OPTIONS -> launch(context, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            Diagnosis.Fix.NOTIFICATION_SETTINGS -> if (pkg != null) notificationSettings(context, pkg)
            Diagnosis.Fix.NONE -> Unit
        }
    }

    fun appInfo(context: Context, pkg: String) =
        launch(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    /** The app's notification page, where sound and pop-ups can be turned off per kind; App info where it is missing. */
    fun notificationSettings(context: Context, pkg: String) {
        val direct = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        if (!launch(context, direct)) appInfo(context, pkg)
    }

    /**
     * The app's own "Alarms & reminders" page (Android 12+), where its exact alarms can be taken away;
     * App info where that page is missing (older Android, or an app that never asked for exact alarms).
     */
    fun exactAlarms(context: Context, pkg: String) {
        val direct = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg"))
        if (Build.VERSION.SDK_INT < 31 || !launch(context, direct)) appInfo(context, pkg)
    }

    fun usageAccess(context: Context) {
        // Some phones open the app's own page with the package URI; fall back to the list.
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
        if (!launch(context, direct)) launch(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    /** The system asks once and shows its own yes/no dialog; Activity+ never changes the setting itself. */
    fun ignoreBatteryOptimizations(context: Context) {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        if (!launch(context, direct)) launch(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    /** Where the user lets Activity+ post Live Updates; the app's notification page where that screen is missing. */
    fun liveUpdateSettings(context: Context) {
        val extra = { action: String -> Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) }
        if (Build.VERSION.SDK_INT >= 36 && launch(context, extra(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS))) return
        launch(context, extra(Settings.ACTION_APP_NOTIFICATION_SETTINGS))
    }

    /** Android's page for this app's notifications, where they are switched on again. */
    fun appNotifications(context: Context) =
        launch(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))

    /** Android's update screen. Its action is not public API, so the phone info page where it is missing. */
    fun systemUpdates(context: Context) {
        if (!launch(context, Intent("android.settings.SYSTEM_UPDATE_SETTINGS"))) launch(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
    }

    /** The list of apps allowed to skip battery optimisation, and with it Doze. */
    fun batteryOptimizations(context: Context) = launch(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    /** Network & internet: Wi-Fi, mobile network, airplane mode. */
    fun networkSettings(context: Context) = launch(context, Intent(Settings.ACTION_WIRELESS_SETTINGS))

    fun website(context: Context) = launch(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://activityplus.xyz")))

    /** Android asks before it removes the app, every time; App info where that dialog is missing. */
    fun uninstall(context: Context, pkg: String) {
        if (!launch(context, Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))) appInfo(context, pkg)
    }

    /** The Shizuku app itself; nothing happens when it is not installed. */
    fun openShizuku(context: Context) {
        context.packageManager.getLaunchIntentForPackage(ProShell.SHIZUKU_PACKAGE)?.let { launch(context, it) }
    }

    /** Where to get Shizuku: its store page, or its website on a phone without a store. */
    fun getShizuku(context: Context) {
        val store = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${ProShell.SHIZUKU_PACKAGE}"))
        if (!launch(context, store)) launch(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
    }

    /**
     * The one place that starts another app's screen. A phone may lack any of them (vendors remove settings
     * pages, some have no store or browser) or refuse it, so the callers get false and take their fallback.
     */
    private fun launch(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
