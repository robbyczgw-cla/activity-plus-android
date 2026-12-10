package xyz.activityplus.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.AppReport
import xyz.activityplus.android.core.AppReport.Input
import xyz.activityplus.android.core.AppReport.Measure
import xyz.activityplus.android.core.AppReport.Missing
import xyz.activityplus.android.share.ReportCardImage
import xyz.activityplus.android.ui.screens.AppReportContent
import xyz.activityplus.android.ui.screens.AppReportState

/** The report card at the top of the app detail, in every state a user can meet. */
class AppReportCardsTest : CardTest() {
    private val pkg = "com.example.chat"
    private val others = (1..40).associate { "app.$it" to it * 100.0 }
    private val population = others.keys + pkg

    private fun ready(inputs: Map<Measure, Input>, extras: AppReportExtras = AppReportExtras()) =
        AppReportState.Ready(AppReport.card(pkg, inputs, population), extras)

    private fun values(subject: Double, scale: Double = 1.0) =
        Input.Values(others.mapValues { it.value * scale } + (pkg to subject), absentIsZero = true)

    private fun showCard(state: AppReportState) = show { AppReportContent(state, "Chat", onPro = {}) }

    @Test fun loadingSaysSo() {
        showCard(AppReportState.Loading)
        shown(str(R.string.ar_title))
        shown(str(R.string.loading))
    }

    @Test fun failedReadSaysHowToRetry() {
        showCard(AppReportState.Failed)
        shown(str(R.string.ar_failed))
    }

    @Test fun summaryRowHasNoCard() {
        showCard(AppReportState.NotAnApp)
        shown(str(R.string.ar_not_app))
    }

    @Test fun withoutUsageAccessSaysWhatIsNeeded() {
        showCard(ready(AppReport.unavailable(Missing.NO_USAGE_ACCESS)))
        shown(str(R.string.ar_no_access))
        absent(str(R.string.share_image))
        absent(str(R.string.ar_overall_none))
    }

    @Test fun noDataAtAllSaysWhyForEveryCategory() {
        showCard(ready(AppReport.unavailable(Missing.NOT_RECORDED_YET)))
        shown(str(R.string.ar_overall_none))
        shown(str(R.string.ar_cat_wakeups))
        shown(str(R.string.ar_m_not_yet))
        // Nothing marked, so nothing to share; every category, interruptions included, says why.
        absent(str(R.string.share_image))
        shown(str(R.string.ar_cat_interruptions))
    }

    @Test fun partialDataOfAUserWithoutProMarksWhatItCan() {
        val inputs = AppReport.unavailable(Missing.NEEDS_GRANT) + mapOf(
            Measure.SCREEN_POWER to Input.Values(others.mapValues { it.value * 10 } + (pkg to 800.0), absentIsZero = false),
            Measure.BACKGROUND_BYTES to values(3_850.0 * 1e5, scale = 1e5),
            Measure.STORAGE_SIZE to Input.Values(others.mapValues { it.value * 1e6 } + (pkg to 150_000_000.0), absentIsZero = false),
            Measure.STORAGE_GROWTH to Input.Unavailable(Missing.TOO_FEW_DAYS, 1),
        )
        val state = ready(inputs)
        showCard(state)
        // Background data: above 38 of 40 apps (0.95): D, and the overall mark names it.
        shown(str(R.string.ar_overall_a11y, "D"))
        shown(str(R.string.ar_overall_weakest, str(R.string.ar_cat_data)))
        shown(str(R.string.ar_overall_from, 3, state.card.shown.size))
        shown(str(R.string.ar_more_than, 95))
        // Battery on screen under the floor: A, whatever the others do.
        shown(str(R.string.ar_low))
        shown(str(R.string.ar_m_grant))
        shown(str(R.string.es_set_up))
        shown(str(R.string.share_image))
        shown(str(R.string.share_text))
    }

    @Test fun fullDataShowsEveryCategoryWithItsValue() {
        val inputs = mapOf(
            Measure.SCREEN_POWER to Input.Values(others.mapValues { it.value * 10 } + (pkg to 2_000.0), absentIsZero = false),
            Measure.BACKGROUND_MAH to values(1.0),
            Measure.WAKEUPS to Input.Values(others.mapValues { it.value / 100 } + (pkg to 42.0), absentIsZero = true),
            Measure.WAKELOCK to values(10.0),
            Measure.BACKGROUND_BYTES to values(0.0),
            Measure.STORAGE_SIZE to Input.Values(others.mapValues { it.value * 1e6 } + (pkg to 150_000_000.0), absentIsZero = false),
            Measure.STORAGE_GROWTH to Input.Values(others + (pkg to 0.0), absentIsZero = false),
            Measure.PROBLEM_EXITS to values(0.0),
            Measure.SENSOR_BACKGROUND to values(0.0),
        )
        val state = ready(inputs, AppReportExtras(batteryMwh = 19_250.0, growthDays = 7.0))
        showCard(state)
        // 42 wakeups a day is more than all 40 others (1..40): F.
        shown(str(R.string.ar_overall_a11y, "F"))
        shown(str(R.string.ar_overall_weakest, str(R.string.ar_cat_wakeups)))
        shown(plural(R.plurals.ar_v_wakeups, 42, 42))
        shown(str(R.string.ar_more_than_all))
        shown(str(R.string.ar_v_crashes_none, AppReport.DAYS))
        shown(str(R.string.ar_v_sensors_none, AppReport.DAYS))
        absent(str(R.string.ar_overall_from, state.card.graded, state.card.shown.size))
        absent(str(R.string.es_set_up))
        shown(str(R.string.share_image))
    }

    @Test fun tooFewAppsSaysHowManyAreNeeded() {
        val few = (1..2).associate { "app.$it" to 1e6 }
        val card = AppReport.card(pkg, mapOf(Measure.WAKEUPS to Input.Values(few + (pkg to 500.0), true)), few.keys + pkg)
        showCard(AppReportState.Ready(card, AppReportExtras()))
        shown(str(R.string.ar_m_apps, 2, AppReport.MIN_OTHERS))
    }

    @Test fun sharedReportNeverNamesThePackage() {
        // An app without a label of its own: the package name must not stand in for it.
        val name = AppReportText.shareName(context, pkg, pkg)
        assertEquals(str(R.string.ar_share_unnamed), name)
        val card = AppReport.card(pkg, mapOf(Measure.WAKEUPS to values(3_850.0)), population)
        val text = AppReportText.text(context, name, card, AppReportExtras()).text
        assertFalse(text.contains(pkg))
        assertTrue(text.contains(str(R.string.ar_cat_wakeups) + ": D · "))
        val image = AppReportText.image(context, name, card, AppReportExtras())
        assertFalse(image.toString().contains(pkg))
        val bitmap = ReportCardImage.render(image)
        assertEquals(1080, bitmap.width)
        assertTrue(bitmap.height > 600)
    }
}
