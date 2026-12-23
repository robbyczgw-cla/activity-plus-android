package xyz.activityplus.android.core

/**
 * 72-hour new-app probation ("First-Week Behavior Check-in"). Pure, so the windows, thresholds,
 * exclusions, and sorting are unit-tested without Android.
 *
 * Day 1 after installing an app is full of one-time setup (sign-in, sync, downloads). During the
 * first [PROBATION_HOURS] hours the app is only watched; once 72 hours have passed, settled
 * behavior (Days 2+) is checked against conservative thresholds and only measured facts are shown.
 */
object NewAppProbation {
    const val PROBATION_HOURS = 72L
    const val MAX_AGE_DAYS = 14L
    const val DAY_ONE_HOURS = 24L

    const val HOUR_MS = 3_600_000L
    const val DAY_MS = 86_400_000L

    /** Conservative thresholds for settled behavior after Day 1. */
    const val HIGH_WAKEUPS_PER_DAY = 50.0
    const val LONG_WAKELOCK_MIN_PER_DAY = 20.0
    const val HEAVY_BG_MAH_PER_DAY = 30.0
    const val BG_SENSOR_MIN = 3
    const val CRASHES_MIN = 2
    const val NOISY_NOTIFICATIONS_PER_DAY = 15.0
    const val HEAVY_BG_DATA_BYTES_PER_DAY = 50_000_000.0

    enum class FlagKind {
        HIGH_WAKEUPS,
        LONG_WAKELOCKS,
        BG_SENSOR,
        CRASHES,
        NOISY_NOTIFICATIONS,
        HEAVY_BG_DATA,
        HEAVY_BG_BATTERY,
    }

    /** What can be looked at. Which of them really was depends on the grants and on how long Activity+ measured. */
    enum class Signal { WAKEUPS, BATTERY, SENSORS, CRASHES, NOTIFICATIONS, DATA }

    data class Flag(val kind: FlagKind, val value: Double)

    data class AppSignals(
        val pkg: String,
        val label: String,
        val installedMillis: Long,
        val settledWakeupsPerDay: Double? = null,
        val settledWakelockMinPerDay: Double? = null,
        val settledBgMahPerDay: Double? = null,
        val bgSensorsAfterDayOne: Int = 0,
        val crashes: Int = 0,
        val notificationsPerDay: Double? = null,
        val bgDataBytesPerDay: Double? = null,
        val measured: Set<Signal> = emptySet(),
    )

    /** [READY_UNMEASURED]: the three days are over, but nothing was measured, so calling the app quiet would be a guess. */
    enum class Status { WATCHING, READY_NOTABLE, READY_QUIET, READY_UNMEASURED }

    data class Entry(
        val pkg: String,
        val label: String,
        val installedMillis: Long,
        val hoursInstalled: Long,
        val status: Status,
        val flags: List<Flag>,
        val measured: Set<Signal> = emptySet(),
    )

    /** Stable key for remembering dismissed check-ins; reinstalling the same package starts a new probation. */
    fun dismissKey(pkg: String, installedMillis: Long): String = "$pkg@$installedMillis"

    /** 1-based day inside the 72-hour watching window (Day 1, Day 2, or Day 3 of 3). */
    fun dayOfProbation(hoursInstalled: Long): Int =
        ((hoursInstalled / 24L).toInt() + 1).coerceIn(1, (PROBATION_HOURS / 24L).toInt())

    fun evaluate(
        apps: List<AppSignals>,
        nowMillis: Long,
        dismissed: Set<String> = emptySet(),
        ownPackage: String? = null,
    ): List<Entry> {
        val maxAgeMillis = MAX_AGE_DAYS * DAY_MS
        val out = ArrayList<Entry>()
        for (app in apps) {
            if (app.pkg.isBlank() || app.pkg == ownPackage || app.pkg.startsWith("#")) continue
            if (app.installedMillis <= 0L || app.installedMillis > nowMillis) continue
            val ageMillis = nowMillis - app.installedMillis
            if (ageMillis > maxAgeMillis) continue
            if (dismissKey(app.pkg, app.installedMillis) in dismissed) continue

            val hoursInstalled = ageMillis / HOUR_MS
            if (hoursInstalled < PROBATION_HOURS) {
                out += Entry(app.pkg, app.label, app.installedMillis, hoursInstalled, Status.WATCHING, emptyList())
                continue
            }

            val flags = collectFlags(app)
            val status = when {
                flags.isNotEmpty() -> Status.READY_NOTABLE
                app.measured.isEmpty() -> Status.READY_UNMEASURED
                else -> Status.READY_QUIET
            }
            out += Entry(app.pkg, app.label, app.installedMillis, hoursInstalled, status, flags, app.measured)
        }
        return out.sortedWith(
            compareBy<Entry> { statusOrder(it.status) }
                .thenByDescending { it.flags.size }
                .thenByDescending { it.installedMillis }
                .thenBy { it.label }
        )
    }

    private fun collectFlags(app: AppSignals): List<Flag> = buildList {
        app.settledWakeupsPerDay?.takeIf { it.isFinite() && it >= HIGH_WAKEUPS_PER_DAY }?.let {
            add(Flag(FlagKind.HIGH_WAKEUPS, it))
        }
        app.settledWakelockMinPerDay?.takeIf { it.isFinite() && it >= LONG_WAKELOCK_MIN_PER_DAY }?.let {
            add(Flag(FlagKind.LONG_WAKELOCKS, it))
        }
        app.settledBgMahPerDay?.takeIf { it.isFinite() && it >= HEAVY_BG_MAH_PER_DAY }?.let {
            add(Flag(FlagKind.HEAVY_BG_BATTERY, it))
        }
        if (app.bgSensorsAfterDayOne >= BG_SENSOR_MIN) {
            add(Flag(FlagKind.BG_SENSOR, app.bgSensorsAfterDayOne.toDouble()))
        }
        if (app.crashes >= CRASHES_MIN) {
            add(Flag(FlagKind.CRASHES, app.crashes.toDouble()))
        }
        app.notificationsPerDay?.takeIf { it.isFinite() && it >= NOISY_NOTIFICATIONS_PER_DAY }?.let {
            add(Flag(FlagKind.NOISY_NOTIFICATIONS, it))
        }
        app.bgDataBytesPerDay?.takeIf { it.isFinite() && it >= HEAVY_BG_DATA_BYTES_PER_DAY }?.let {
            add(Flag(FlagKind.HEAVY_BG_DATA, it))
        }
    }

    private fun statusOrder(status: Status): Int = when (status) {
        Status.READY_NOTABLE -> 0
        Status.READY_QUIET -> 1
        Status.READY_UNMEASURED -> 2
        Status.WATCHING -> 3
    }
}
