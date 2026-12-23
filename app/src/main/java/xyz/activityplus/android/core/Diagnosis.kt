package xyz.activityplus.android.core

/**
 * "Why is my phone slow?" Plain rules over what Android lets us see. Each finding names the
 * evidence and, where there is one, the app and the system screen that fixes it. No cleaner,
 * no task killer: Android restarts killed apps, and the system settings are the real fix.
 */
object Diagnosis {
    enum class Severity { INFO, WARN, BAD }

    enum class Kind {
        STORAGE_FULL, LOW_MEMORY, HOT, POWER_SAVE, TOP_DRAIN_APP, BACKGROUND_SERVICE,
        BACKGROUND_DATA, UNUSUAL_DATA, SCREEN_OFF_DRAIN, BATTERY_WORN, LONG_UPTIME, SLOW_ANIMATIONS, UNUSED_APPS, WAKELOCK_LIMIT,
        SINCE_UPDATE,
        THROTTLING_APP,
        BACKGROUND_LOCATION,
        DOZE_ALARM,
        REPEATED_EXITS,
        NOISY_NOTIFICATIONS,
    }

    enum class Fix { STORAGE_SETTINGS, APP_INFO, BATTERY_SAVER, BATTERY_USAGE, DEVELOPER_OPTIONS, NOTIFICATION_SETTINGS, NONE }

    data class Finding(
        val kind: Kind,
        val severity: Severity,
        val fix: Fix,
        val pkg: String? = null,
        val app: String? = null,
        /** Numbers the text needs, named per kind (see the string resources). */
        val values: Map<String, Double> = emptyMap(),
        /** Extra apps for list findings (unused apps). */
        val apps: List<String> = emptyList(),
    )

    data class Input(
        val storageFreeBytes: Long,
        val storageTotalBytes: Long,
        val memAvailableBytes: Long,
        val memThresholdBytes: Long,
        val lowMemory: Boolean,
        val thermal: ThermalStatus,
        val batteryTempC: Double,
        val powerSave: Boolean,
        val uptimeSeconds: Long,
        val healthFraction: Double?,
        val batteryHealth: BatteryHealth,
        val animatorScale: Float,
        val foregroundLabel: String?,
        /** Today's usage per app. */
        val apps: List<AppUsage>,
        /** Today's measured energy per package, including [DrainTracker.SCREEN_OFF]. */
        val energy: Map<String, Pair<Double, Double>>,
        val capacityMah: Double?,
        val voltage: Double,
        val nowMillis: Long,
        /** Activity+ itself: it is on screen whenever someone checks, so it is never the culprit. */
        val ownPackage: String? = null,
        /** VPN apps keep a service on purpose; that is not a background problem. */
        val vpnPackages: Set<String> = emptySet(),
        /** Apps regularly above Google's wakelock limit (see [WakeLimit.flagged]) with the name to show. */
        val wakeLimit: List<Pair<WakeLimit.Verdict, String>> = emptyList(),
        /** Recent updates with the name to show; the strong increases after them become findings (see [SinceUpdate]). */
        val sinceUpdate: List<Pair<SinceUpdate.Result, String>> = emptyList(),
        /** Apps that regularly make the phone throttle (see [Thermal.regular]) with the name to show, worst first. */
        val throttlers: List<Pair<Thermal.AppHeat, String>> = emptyList(),
        /** Apps that kept using location in the background (see [SensorLog.manyInBackground]) with the name to show. */
        val backgroundLocation: List<Pair<SensorLog.BackgroundUse, String>> = emptyList(),
        /** Apps with a short repeating exact alarm allowed in Doze ([Schedule.costly]) with the name to show. */
        val dozeAlarms: List<Pair<Schedule.Costly, String>> = emptyList(),
        /** Apps whose notifications interrupted very often today ([Interrupters.noisy]) with the name to show. */
        val noisyApps: List<Pair<Interrupters.Count, String>> = emptyList(),
        /** What is normal per app for data on one day (see [Unusual]). */
        val usualData: Map<String, Unusual.Usual> = emptyMap(),
    )

    private const val GB = 1_000_000_000L

    fun run(i: Input): List<Finding> {
        val out = ArrayList<Finding>()
        val labels = i.apps.associate { it.pkg to it.label }

        // Storage: Android slows down and stops installing updates when it runs out.
        val freeFraction = if (i.storageTotalBytes > 0) i.storageFreeBytes.toDouble() / i.storageTotalBytes else 1.0
        if (freeFraction < 0.10 || i.storageFreeBytes < 3 * GB) {
            out += Finding(
                Kind.STORAGE_FULL,
                if (freeFraction < 0.05 || i.storageFreeBytes < GB) Severity.BAD else Severity.WARN,
                Fix.STORAGE_SETTINGS,
                values = mapOf("free" to i.storageFreeBytes.toDouble(), "total" to i.storageTotalBytes.toDouble()),
            )
        }

        if (i.lowMemory || i.memAvailableBytes < i.memThresholdBytes * 1.3) {
            out += Finding(
                Kind.LOW_MEMORY, Severity.WARN, Fix.NONE,
                app = i.foregroundLabel,
                values = mapOf("available" to i.memAvailableBytes.toDouble()),
            )
        }

        if (i.thermal >= ThermalStatus.MODERATE || i.batteryTempC >= 42) {
            out += Finding(
                Kind.HOT,
                if (i.thermal >= ThermalStatus.SEVERE || i.batteryTempC >= 45) Severity.BAD else Severity.WARN,
                Fix.NONE,
                app = i.foregroundLabel,
                values = mapOf("temp" to i.batteryTempC, "status" to i.thermal.ordinal.toDouble()),
            )
        }

        if (i.powerSave) out += Finding(Kind.POWER_SAVE, Severity.INFO, Fix.BATTERY_SAVER)

        // The app that used the most battery on screen today, if it stands out.
        val appEnergy = i.energy.filterKeys { !it.startsWith("#") && it != i.ownPackage }
        val screenOnTotal = i.energy.filterKeys { it != DrainTracker.SCREEN_OFF }.values.sumOf { it.first }
        appEnergy.maxByOrNull { it.value.first }?.let { (pkg, v) ->
            val (mwh, seconds) = v
            if (mwh >= 300 && screenOnTotal > 0 && mwh / screenOnTotal >= 0.3) {
                out += Finding(
                    Kind.TOP_DRAIN_APP, Severity.INFO, Fix.APP_INFO, pkg, labels[pkg] ?: pkg,
                    values = mapOf("mwh" to mwh, "seconds" to seconds, "share" to mwh / screenOnTotal),
                )
            }
        }

        // Foreground services: working in the background with a notification for hours.
        i.apps.filter {
            it.serviceSeconds >= 3 * 3600 && it.screenSeconds < 15 * 60 && !it.system &&
                it.pkg != i.ownPackage && it.pkg !in i.vpnPackages
        }
            .sortedByDescending { it.serviceSeconds }
            .take(2)
            .forEach {
                out += Finding(
                    Kind.BACKGROUND_SERVICE, Severity.WARN, Fix.APP_INFO, it.pkg, it.label,
                    values = mapOf("seconds" to it.serviceSeconds.toDouble()),
                )
            }

        // Much more data than ever measured. Over Wi-Fi that is often a download the user started, so only
        // mobile data, which costs money and battery, makes it a warning.
        val unusualData = i.apps.filter { it.pkg != i.ownPackage }
            .mapNotNull { a -> Unusual.data(a.totalBytes, i.usualData[a.pkg])?.let { a to it } }
            .sortedByDescending { it.first.mobileBytes }.take(2)
        unusualData.forEach { (a, hit) ->
            out += Finding(
                Kind.UNUSUAL_DATA, if (a.mobileBytes >= 200_000_000) Severity.WARN else Severity.INFO, Fix.APP_INFO, a.pkg, a.label,
                values = mapOf("bytes" to hit.today, "mobile" to a.mobileBytes.toDouble(), "usual" to hit.usual.median, "days" to hit.usual.days.toDouble()),
            )
        }

        // The same app is not told twice.
        val told = out.filter { it.kind == Kind.UNUSUAL_DATA && it.severity == Severity.WARN }.map { it.pkg }
        i.apps.filter { it.backgroundBytes >= 300_000_000 && it.pkg != SYSTEM_ROW && it.pkg !in told }
            .maxByOrNull { it.backgroundBytes }
            ?.let {
                out += Finding(
                    Kind.BACKGROUND_DATA, Severity.WARN, Fix.APP_INFO, it.pkg, it.label,
                    values = mapOf("bytes" to it.backgroundBytes.toDouble(), "mobile" to it.mobileBytes.toDouble()),
                )
            }

        // Google Play's own bar for "excessive partial wake lock"; the two worst apps are enough for a list.
        i.wakeLimit.take(2).forEach { (v, label) ->
            out += Finding(
                Kind.WAKELOCK_LIMIT, Severity.WARN, Fix.APP_INFO, v.pkg, label,
                values = mapOf("days" to v.exceededDays.toDouble(), "measured" to v.measuredDays.toDouble(), "worst" to v.worstMs / 1000.0),
            )
        }

        // An update is the likeliest suspect for a sudden change; say so, name the version, and leave the decision to the user.
        i.sinceUpdate.mapNotNull { (r, label) -> r.strongest?.let { Triple(r, it, label) } }
            .sortedByDescending { it.second.magnitude }
            .distinctBy { it.first.update.pkg }
            .take(2)
            .forEach { (r, c, label) ->
                out += Finding(
                    Kind.SINCE_UPDATE,
                    if (c.metric in SinceUpdate.WHILE_ASLEEP) Severity.WARN else Severity.INFO,
                    Fix.APP_INFO, r.update.pkg, label,
                    values = mapOf(
                        "metric" to c.metric.ordinal.toDouble(), "before" to c.before, "after" to c.after,
                        "time" to r.update.timeMillis.toDouble(),
                    ),
                    // The new version name rides along, as the values are numbers only.
                    apps = listOfNotNull(r.update.newName),
                )
            }
        // The app on screen when Android keeps slowing the phone down: a game or the camera, not the phone's fault.
        i.throttlers.take(2).forEach { (a, label) ->
            out += Finding(
                Kind.THROTTLING_APP, Severity.WARN, Fix.NONE, a.pkg, label,
                values = mapOf(
                    "episodes" to a.episodes.toDouble(), "days" to a.episodeDays.toDouble(),
                    "seconds" to a.throttledMinutes * 60.0, "temp" to a.maxTempC,
                ),
            )
        }
        // Location in the background costs battery on every request; the sensor log counts them (30 minute readings).
        i.backgroundLocation.take(2).forEach { (u, label) ->
            out += Finding(
                Kind.BACKGROUND_LOCATION, Severity.WARN, Fix.APP_INFO, u.pkg, label,
                values = mapOf("uses" to u.uses.toDouble()),
            )
        }
        // Exact alarms allowed in Doze at least every half hour (Schedule.SHORT_INTERVAL_MS): each breaks deep sleep.
        i.dozeAlarms.take(2).forEach { (c, label) ->
            out += Finding(
                Kind.DOZE_ALARM, Severity.WARN, Fix.APP_INFO, c.pkg, label,
                values = mapOf("interval" to c.intervalMs / 1000.0, "tonight" to c.tonight.toDouble()),
            )
        }

        // Not a fault, so only info: but each one costs attention, and the screen-ons cost battery.
        i.noisyApps.filter { it.first.pkg != i.ownPackage }.take(2).forEach { (c, label) ->
            out += Finding(
                Kind.NOISY_NOTIFICATIONS, Severity.INFO, Fix.NOTIFICATION_SETTINGS, c.pkg, label,
                values = mapOf("times" to c.times.toDouble(), "screenOn" to c.screenOn.toDouble()),
            )
        }

        // Screen-off drain above ~2 % per hour means something keeps the phone awake.
        val off = i.energy[DrainTracker.SCREEN_OFF]
        if (off != null && off.second >= 2 * 3600 && i.capacityMah != null && i.voltage > 0) {
            val percentPerHour = off.first / (off.second / 3600) / (i.capacityMah * i.voltage) * 100
            if (percentPerHour >= 2) {
                out += Finding(
                    Kind.SCREEN_OFF_DRAIN, if (percentPerHour >= 4) Severity.BAD else Severity.WARN, Fix.BATTERY_USAGE,
                    values = mapOf("percentPerHour" to percentPerHour, "seconds" to off.second),
                )
            }
        }

        val worn = i.healthFraction?.let { it < 0.80 } ?: false
        if (worn || i.batteryHealth in setOf(BatteryHealth.DEAD, BatteryHealth.FAILURE, BatteryHealth.OVER_VOLTAGE)) {
            out += Finding(
                Kind.BATTERY_WORN, Severity.WARN, Fix.NONE,
                values = listOfNotNull(i.healthFraction?.let { "health" to it }).toMap(),
            )
        }

        if (i.uptimeSeconds >= 14 * 86_400) {
            out += Finding(Kind.LONG_UPTIME, Severity.INFO, Fix.NONE, values = mapOf("seconds" to i.uptimeSeconds.toDouble()))
        }

        if (i.animatorScale > 1.0f) {
            out += Finding(
                Kind.SLOW_ANIMATIONS, Severity.INFO, Fix.DEVELOPER_OPTIONS,
                values = mapOf("scale" to i.animatorScale.toDouble()),
            )
        }

        // Unused apps only matter when space is short.
        if (out.any { it.kind == Kind.STORAGE_FULL }) {
            val cutoff = i.nowMillis - 60L * 86_400_000
            val unused = i.apps.filter {
                !it.system && it.lastUsedMillis in 1 until cutoff && it.installedMillis < cutoff && it.storageBytes > 200_000_000
            }.sortedByDescending { it.storageBytes }
            if (unused.isNotEmpty()) {
                out += Finding(
                    Kind.UNUSED_APPS, Severity.INFO, Fix.APP_INFO, unused.first().pkg, unused.first().label,
                    values = mapOf("bytes" to unused.sumOf { it.storageBytes }.toDouble(), "count" to unused.size.toDouble()),
                    apps = unused.take(5).map { it.label },
                )
            }
        }

        return out.sortedByDescending { it.severity }
    }
}
