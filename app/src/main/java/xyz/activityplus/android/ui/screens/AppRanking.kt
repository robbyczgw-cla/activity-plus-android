package xyz.activityplus.android.ui.screens

import xyz.activityplus.android.core.AppUsage
import xyz.activityplus.android.core.Unusual

enum class AppSort { BATTERY, SCREEN, DATA, MOBILE, BACKGROUND_DATA, BACKGROUND, STORAGE, INTERRUPTIONS }

/** One row: everything known about an app for the range, including measured battery. */
data class AppRow(
    val usage: AppUsage,
    val mwh: Double,
    val usualMwh: Double?,
    val interruptions: Int = 0,
    val unusualData: Unusual.Hit? = null,
    val unusualScreen: Unusual.Hit? = null,
) {
    /** "3.2×" when today is far above the app's usual day. */
    val unusual: Double? get() = usualMwh?.takeIf { it >= 50 }?.let { mwh / it }?.takeIf { it >= 2.5 && mwh >= 200 }

    /** One unit per ranking. Foreground service time and background traffic are independent. */
    fun value(sort: AppSort): Double? = when (sort) {
        AppSort.BATTERY -> mwh.takeIf { it > 0 }
        AppSort.SCREEN -> usage.screenSeconds.toDouble()
        AppSort.DATA -> usage.totalBytes.toDouble()
        AppSort.MOBILE -> usage.mobileBytes.toDouble()
        AppSort.BACKGROUND_DATA -> usage.backgroundBytes.toDouble()
        AppSort.BACKGROUND -> usage.serviceSeconds.toDouble()
        AppSort.STORAGE -> if (usage.appBytes != null && usage.dataBytes != null) (usage.appBytes + usage.dataBytes).toDouble() else null
        AppSort.INTERRUPTIONS -> interruptions.toDouble()
    }

    val active: Boolean get() = mwh > 0 || usage.screenSeconds > 0 || usage.totalBytes > 0 ||
        usage.serviceSeconds > 0 || interruptions > 0 || usage.launches > 0
}

internal fun AppsData.appRows(): List<AppRow> {
    val times = interruptions.total().associate { it.pkg to it.times }
    return apps.map { u ->
        AppRow(
            u, energy[u.pkg]?.first ?: 0.0, usualEnergy[u.pkg], times[u.pkg] ?: 0,
            unusualData = Unusual.data(u.totalBytes, usual.data[u.pkg]),
            unusualScreen = Unusual.screen(u.screenSeconds, usual.screen[u.pkg]),
        )
    }
}

internal fun List<AppRow>.ranked(sort: AppSort) = sortedWith(
    compareByDescending<AppRow> { it.value(sort) }
        .thenByDescending { it.usage.screenSeconds }
        .thenByDescending { it.usage.totalBytes }
        .thenBy { it.usage.label }
        .thenBy { it.usage.pkg },
)

/** A search or a favorites list can find inactive apps too. The default list focuses on recent activity. */
internal fun List<AppRow>.matchingApps(sort: AppSort, query: String, favoritesOnly: Set<String>?): List<AppRow> {
    val term = query.trim()
    return filter { row ->
        val u = row.usage
        (favoritesOnly == null || u.pkg in favoritesOnly) &&
            (term.isNotEmpty() || favoritesOnly != null || sort == AppSort.STORAGE || row.active) &&
            (term.isEmpty() || u.label.contains(term, ignoreCase = true) ||
                (!u.pkg.startsWith("#") && u.pkg.contains(term, ignoreCase = true)))
    }
}
