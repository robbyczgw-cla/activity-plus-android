package xyz.activityplus.android.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config
import xyz.activityplus.android.R
import xyz.activityplus.android.Tab
import xyz.activityplus.android.core.AppUsage
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.ui.screens.AppSort
import xyz.activityplus.android.ui.screens.AppsData
import xyz.activityplus.android.ui.screens.TodayStrip
import xyz.activityplus.android.ui.screens.Verdict

class OverviewTest : CardTest() {
    @Test fun noAllClearDuringLoading() {
        show { Verdict(Loaded.Loading, null, false, true) {} }
        shown(str(R.string.diag_checking))
        absent(str(R.string.verdict_fine))
    }

    @Test fun failedReadOffersDetailedCheck() {
        var opened: Tab? = null
        show { Verdict(Loaded.Failed, null, false, true) { opened = it } }
        absent(str(R.string.verdict_fine))
        rule.onNodeWithText(str(R.string.fix063_read_failed)).performClick()
        assertEquals(Tab.DIAGNOSIS, opened)
    }

    @Test fun noPromiseOfAlertsWhenRecordingIsOff() {
        show { Verdict(Loaded.Value(emptyList()), null, false, false) {} }
        shown(str(R.string.today_paused))
        absent(str(R.string.verdict_fine_body))
    }

    @Test @Config(qualifiers = "w320dp-h640dp")
    fun todayLeadsToMatchingRankings() {
        val app = AppUsage("test", "App", false, 120, 1, 0, 100, 200, 80, null, null, null, 0, 0)
        val system = app.copy(pkg = "#system", screenSeconds = 0, wifiBytes = 90, mobileBytes = 0)
        val data = AppsData(listOf(app, system), emptyMap(), emptyMap())
        var chosen: AppSort? = null
        show { TodayStrip(data) { chosen = it } }
        rule.onNodeWithText(Format.duration(120)).performClick()
        assertEquals(AppSort.SCREEN, chosen)
        rule.onNodeWithText(Format.bytes(390).toString()).performClick()
        assertEquals(AppSort.DATA, chosen)
    }
}
