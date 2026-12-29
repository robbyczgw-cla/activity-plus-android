package xyz.activityplus.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.AppUsage
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.ui.screens.AppRow
import xyz.activityplus.android.ui.screens.AppRowView
import xyz.activityplus.android.ui.screens.AppSearch
import xyz.activityplus.android.ui.screens.AppSort
import xyz.activityplus.android.ui.screens.matchingApps
import xyz.activityplus.android.ui.screens.ranked

private val appUsage = AppUsage(
    pkg = "org.example.maps", label = "Meine Karten", system = false, screenSeconds = 0,
    launches = 0, serviceSeconds = 0, wifiBytes = 0, mobileBytes = 0, backgroundBytes = 0,
    appBytes = null, dataBytes = null, cacheBytes = null, lastUsedMillis = 0, installedMillis = 0,
)

class AppRankingTest {
    private val quiet = AppRow(appUsage, 0.0, null)
    private val active = (1..100).map {
        AppRow(appUsage.copy(pkg = "org.app.$it", label = "App $it", screenSeconds = it.toLong()), 0.0, null)
    }

    @Test fun lookupIncludesInactiveAppsAndAppsBeyondTheOriginalLimit() {
        val sort = AppSort.SCREEN
        val rows = (active + quiet).ranked(sort)
        assertEquals(100, rows.matchingApps(sort, "   ", null).size)
        assertEquals(quiet, rows.matchingApps(sort, "  kARten ", null).single())
        assertEquals(quiet, rows.matchingApps(sort, "EXAMPLE.MAPS", null).single())
        assertEquals(active[0], rows.matchingApps(sort, "org.app.1", null).last())
        assertTrue(rows.matchingApps(sort, "unknown", null).isEmpty())
    }

    @Test fun favoritesWorkAcrossRankingsAndRespectSearch() {
        for (sort in AppSort.entries) {
            val rows = (active + quiet).ranked(sort)
            val filter = setOf(appUsage.pkg, "removed.package")
            assertEquals(quiet, rows.matchingApps(sort, "", filter).single())
            assertTrue(rows.matchingApps(sort, "App 42", filter).isEmpty())
            assertTrue(rows.matchingApps(sort, "", emptySet()).isEmpty())
        }
    }

    @Test fun trafficAndServiceDurationAreRankedInSeparateUnits() {
        val music = quiet.copy(usage = appUsage.copy(serviceSeconds = 7200, wifiBytes = 1_000_000))
        val transfer = quiet.copy(usage = appUsage.copy(mobileBytes = 80_000, backgroundBytes = 60_000))
        val rows = listOf(music, transfer)
        assertEquals(music, rows.ranked(AppSort.BACKGROUND).first())
        assertEquals(transfer, rows.ranked(AppSort.BACKGROUND_DATA).first())
        assertEquals(music, rows.ranked(AppSort.DATA).first())
        assertEquals(transfer, rows.ranked(AppSort.MOBILE).first())
    }

    @Test fun unavailableSizesStayDistinctFromZeroAndCacheIsIncludedOnce() {
        val empty = quiet.copy(usage = appUsage.copy(appBytes = 0, dataBytes = 0))
        val full = quiet.copy(usage = appUsage.copy(appBytes = 500, dataBytes = 800, cacheBytes = 400))
        assertEquals(1300.0, full.value(AppSort.STORAGE))
        assertNull(quiet.value(AppSort.STORAGE))
        assertNull(quiet.value(AppSort.BATTERY))
        assertEquals(listOf(full, empty, quiet), listOf(quiet, empty, full).ranked(AppSort.STORAGE))
    }

    @Test fun tiedAppsAreStableAcrossDifferentInputOrders() {
        val b = quiet.copy(usage = appUsage.copy(pkg = "org.example.maps.b"))
        val a = quiet.copy(usage = appUsage.copy(pkg = "org.example.maps.a"))
        assertEquals(listOf(a, b), listOf(b, a).ranked(AppSort.MOBILE))
    }
}

class AppRankingCardsTest : CardTest() {
    @Test fun missingStorageDoesNotShowZeroOrTheBatteryAnomaly() {
        val row = AppRow(appUsage, 500.0, 100.0)
        show { AppRowView(row, AppSort.STORAGE, null, Modifier, favorite = true, showPackage = true) {} }
        shown("–")
        shown(appUsage.pkg)
        shown(str(R.string.apps_favorite))
        absent(Format.bytes(0).toString())
        absent(str(R.string.unusual_badge, Format.number(5.0, 1)))
    }

    @Test fun clearingTheQueryKeepsTheFavoritesFilter() {
        show {
            var query by remember { mutableStateOf("Karten") }
            var only by remember { mutableStateOf(false) }
            AppSearch(query, { query = it }, only) { only = it }
        }
        val filter = rule.onNodeWithContentDescription(str(R.string.apps_favorites_only))
        filter.assertIsOff().performClick()
        rule.onNodeWithContentDescription(str(R.string.apps_clear_search)).performClick()
        filter.assertIsOn()
        absent("Karten")
    }
}
