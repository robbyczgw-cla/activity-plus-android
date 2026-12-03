package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.core.AppReport.Category
import xyz.activityplus.android.core.AppReport.Grade
import xyz.activityplus.android.core.AppReport.Input
import xyz.activityplus.android.core.AppReport.Measure
import xyz.activityplus.android.core.AppReport.Missing

class AppReportTest {
    /** [n] other apps with wakeups 100, 200, ...; all of them the user's. */
    private fun others(n: Int, step: Double = 100.0) = (1..n).associate { "app.$it" to it * step }
    private fun population(values: Map<String, Double>) = values.keys + "subject"

    private fun wakeups(subject: Double?, others: Map<String, Double>): AppReport.Result {
        val values = if (subject == null) others else others + ("subject" to subject)
        return AppReport.mark("subject", Measure.WAKEUPS, Input.Values(values, absentIsZero = true), population(others))
    }

    @Test fun scaleFollowsTheShareOfAppsBelow() {
        assertEquals(Grade.A, AppReport.gradeFor(0.0, 40))
        assertEquals(Grade.A, AppReport.gradeFor(0.49, 40))
        assertEquals(Grade.B, AppReport.gradeFor(0.50, 40))
        assertEquals(Grade.C, AppReport.gradeFor(0.75, 40))
        assertEquals(Grade.D, AppReport.gradeFor(0.90, 40))
        assertEquals(Grade.F, AppReport.gradeFor(0.97, 40))
        assertEquals(Grade.F, AppReport.gradeFor(1.0, 40))
    }

    @Test fun withFewAppsTheHighestIsNoF() {
        assertEquals(Grade.D, AppReport.gradeFor(1.0, AppReport.MIN_OTHERS_FOR_F - 1))
        assertEquals(Grade.F, AppReport.gradeFor(1.0, AppReport.MIN_OTHERS_FOR_F))
    }

    @Test fun aValueAboveAllOfManyAppsIsF() {
        val r = wakeups(10_000.0, others(40))
        assertEquals(Grade.F, r.mark!!.grade)
        assertEquals(1.0, r.mark!!.share, 1e-9)
        assertEquals(40, r.mark!!.others)
    }

    @Test fun aValueInTheMiddleIsB() {
        // 40 others at 100..4000; 2050 is above 20 of them: 50 %.
        val r = wakeups(2_050.0, others(40))
        assertEquals(Grade.B, r.mark!!.grade)
        assertEquals(0.5, r.mark!!.share, 1e-9)
    }

    @Test fun belowTheFloorIsAlwaysA() {
        // Every other app woke the phone less, yet a handful of wakeups a day is no bad mark.
        val tiny = (1..40).associate { "app.$it" to 0.0 }
        val r = wakeups(Measure.WAKEUPS.floor, tiny)
        assertEquals(Grade.A, r.mark!!.grade)
        assertTrue(r.mark!!.low)
        val one = AppReport.mark(
            "subject", Measure.BACKGROUND_BYTES,
            Input.Values(tiny + ("subject" to 3_000.0), absentIsZero = true), population(tiny),
        )
        assertEquals(Grade.A, one.mark!!.grade)
    }

    @Test fun tiesCountInTheAppsFavour() {
        // All 30 apps alike: none is below, so none is worse than the others.
        val same = (1..30).associate { "app.$it" to 500.0 }
        val r = wakeups(500.0, same)
        assertEquals(Grade.A, r.mark!!.grade)
        assertEquals(0.0, r.mark!!.share, 1e-9)
    }

    @Test fun tooFewOtherAppsGiveNoMark() {
        val r = wakeups(10_000.0, others(AppReport.MIN_OTHERS - 1))
        assertNull(r.mark)
        assertEquals(Missing.TOO_FEW_APPS, r.missing)
        assertEquals(AppReport.MIN_OTHERS - 1, r.count)
    }

    @Test fun theOnlyAppHasNothingToCompareWith() {
        val r = wakeups(10_000.0, emptyMap())
        assertEquals(Missing.TOO_FEW_APPS, r.missing)
        assertEquals(0, r.count)
    }

    @Test fun absentFromCountersMeansNothingDone() {
        val r = wakeups(null, others(40))
        assertEquals(Grade.A, r.mark!!.grade)
        assertEquals(0.0, r.mark!!.value, 0.0)
    }

    @Test fun absentFromAMeasurementMeansNotMeasured() {
        val values = others(40)
        val r = AppReport.mark(
            "subject", Measure.SCREEN_POWER,
            Input.Values(values, absentIsZero = false, absent = Missing.TOO_LITTLE_USE), population(values),
        )
        assertNull(r.mark)
        assertEquals(Missing.TOO_LITTLE_USE, r.missing)
    }

    @Test fun onlyTheUsersAppsAreCompared() {
        // System services with huge counts are no "other apps" of the user.
        val apps = others(10, step = 1_000.0)
        val system = (1..30).associate { "android.service.$it" to 1e9 }
        val r = AppReport.mark("subject", Measure.WAKEUPS, Input.Values(apps + system + ("subject" to 50_000.0), true), population(apps))
        assertEquals(10, r.mark!!.others)
        assertEquals(1.0, r.mark!!.share, 1e-9)
        // Synthetic rows never count, even when listed.
        val rows = AppReport.mark("subject", Measure.WAKEUPS, Input.Values(apps + ("#system" to 1e9) + ("subject" to 50_000.0), true), population(apps) + "#system")
        assertEquals(10, rows.mark!!.others)
    }

    @Test fun unavailableSourcesKeepTheirReason() {
        val r = AppReport.mark("subject", Measure.BACKGROUND_MAH, Input.Unavailable(Missing.TOO_FEW_DAYS, 2), emptySet())
        assertEquals(Missing.TOO_FEW_DAYS, r.missing)
        assertEquals(2, r.count)
        assertEquals(Category.BACKGROUND_BATTERY, r.category)
    }

    @Test fun categoryTakesTheWorseMeasure() {
        val wake = others(40)
        val awake = others(40, step = 1_000.0)
        val inputs = mapOf(
            Measure.WAKEUPS to Input.Values(wake + ("subject" to 10.0), true),
            Measure.WAKELOCK to Input.Values(awake + ("subject" to 1e9), true),
        )
        val r = AppReport.category("subject", Category.WAKEUPS, inputs, population(wake))
        assertEquals(Measure.WAKELOCK, r.mark!!.measure)
        assertEquals(Grade.F, r.mark!!.grade)
    }

    @Test fun categoryWithOneMeasureMissingUsesTheOther() {
        val sizes = others(40, step = 100_000_000.0)
        val inputs = mapOf(
            Measure.STORAGE_SIZE to Input.Values(sizes + ("subject" to 2_050_000_000.0), false),
            Measure.STORAGE_GROWTH to Input.Unavailable(Missing.TOO_FEW_DAYS, 1),
        )
        val r = AppReport.category("subject", Category.STORAGE, inputs, population(sizes))
        assertEquals(Measure.STORAGE_SIZE, r.mark!!.measure)
        assertEquals(Grade.B, r.mark!!.grade)
    }

    @Test fun categoryWithoutAnyMarkGivesItsMainReason() {
        val inputs = mapOf(
            Measure.WAKEUPS to Input.Unavailable(Missing.NEEDS_GRANT),
            Measure.WAKELOCK to Input.Unavailable(Missing.NEEDS_GRANT),
        )
        val r = AppReport.category("subject", Category.WAKEUPS, inputs, emptySet())
        assertNull(r.mark)
        assertEquals(Missing.NEEDS_GRANT, r.missing)
    }

    @Test fun overallIsTheWorstCategoryAndNamesIt() {
        val apps = others(40)
        val inputs = mapOf(
            Measure.WAKEUPS to Input.Values(apps + ("subject" to 3_850.0), true), // above 38 of 40: D
            Measure.BACKGROUND_BYTES to Input.Values(apps.mapValues { it.value * 1e6 } + ("subject" to 1e3), true), // floor: A
            Measure.PROBLEM_EXITS to Input.Unavailable(Missing.NEEDS_GRANT),
        )
        val card = AppReport.card("subject", inputs, population(apps))
        assertEquals(Grade.D, card.overall)
        assertEquals(listOf(Category.WAKEUPS), card.weakest)
        assertEquals(2, card.graded)
    }

    @Test fun overallNamesEveryCategoryWithTheWorstMark() {
        val apps = others(40)
        val inputs = mapOf(
            Measure.WAKEUPS to Input.Values(apps + ("subject" to 1e6), true),
            Measure.SENSOR_BACKGROUND to Input.Values(apps + ("subject" to 1e6), true),
        )
        val card = AppReport.card("subject", inputs, population(apps))
        assertEquals(Grade.F, card.overall)
        assertEquals(listOf(Category.WAKEUPS, Category.SENSORS), card.weakest)
    }

    @Test fun noDataAtAllGivesNoOverallMark() {
        val card = AppReport.card("subject", emptyMap(), emptySet())
        assertNull(card.overall)
        assertTrue(card.weakest.isEmpty())
        assertEquals(0, card.graded)
        // Nothing wired: every category says so, and the card shows none of them.
        assertTrue(card.results.all { it.missing == Missing.NOT_CONNECTED })
        assertTrue(card.shown.isEmpty())
    }

    @Test fun interruptionsAreGradedLikeTheOtherCategories() {
        // Ten other apps with a few interruptions a day, the subject with far more.
        val values = (1..10).associate { "app$it" to it.toDouble() } + ("subject" to 80.0)
        val card = AppReport.card("subject", mapOf(Measure.INTERRUPTIONS to Input.Values(values, absentIsZero = true)), values.keys)
        val row = card.shown.single { it.category == Category.INTERRUPTIONS }
        assertTrue(row.mark!!.grade > AppReport.Grade.A)
    }

    @Test fun interruptionsStayOutWithoutData() {
        val card = AppReport.card("subject", mapOf(Measure.WAKEUPS to Input.Unavailable(Missing.NEEDS_GRANT)), emptySet())
        assertTrue(card.shown.none { it.category == Category.INTERRUPTIONS })
        assertTrue(card.shown.any { it.category == Category.WAKEUPS })
    }

    @Test fun percentIsRoundedDown() {
        assertEquals(99, AppReport.percentBelow(0.996))
        assertEquals(93, AppReport.percentBelow(0.93))
        assertEquals(100, AppReport.percentBelow(1.0))
        assertEquals(0, AppReport.percentBelow(0.0))
    }
}
