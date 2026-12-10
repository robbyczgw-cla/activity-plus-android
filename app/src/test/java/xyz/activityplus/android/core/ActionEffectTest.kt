package xyz.activityplus.android.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ActionEffectTest {
    private val action = LocalDate.parse("2026-01-10")
    @Test fun excludesActionAndToday() {
        val w = ActionEffect.windows(action, action.plusDays(4))
        assertEquals(7, w.before.size)
        assertEquals(listOf("2026-01-11", "2026-01-12", "2026-01-13"), w.after)
    }
    @Test fun waitsForMeasuredDaysAndBefore() {
        val w = ActionEffect.windows(action, action.plusDays(4))
        assertTrue(ActionEffect.compare(ActionEffect.Metric.DRAIN, mapOf("2026-01-11" to 1.0), w) is ActionEffect.Result.Waiting)
        val short = ActionEffect.windows(action, action.plusDays(3))
        assertTrue(ActionEffect.compare(ActionEffect.Metric.DRAIN, mapOf("2026-01-09" to 2.0), short) is ActionEffect.Result.Waiting)
    }
    @Test fun comparesAmountsAndDirectionIncludingNearZero() {
        val w = ActionEffect.windows(action, action.plusDays(4))
        fun compare(metric: ActionEffect.Metric, b: Double, a: Double) = ActionEffect.compare(metric,
            mapOf("2026-01-09" to b, "2026-01-11" to a, "2026-01-12" to a, "2026-01-13" to a), w) as ActionEffect.Result.Compared
        assertEquals(ActionEffect.Outcome.BETTER, compare(ActionEffect.Metric.DRAIN, 4.0, 1.0).outcome)
        val tiny = compare(ActionEffect.Metric.DRAIN, 0.000001, 2.0)
        assertEquals(ActionEffect.Outcome.WORSE, tiny.outcome)
        assertEquals(0.000001, tiny.before, 0.0000001)
        assertEquals(ActionEffect.Outcome.BETTER, compare(ActionEffect.Metric.DEEP_SLEEP, 0.2, 0.8).outcome)
        assertEquals(ActionEffect.Outcome.NO_CHANGE, compare(ActionEffect.Metric.DRAIN, 2.0, 1.8).outcome)
    }

    @Test
    fun `without the grant only what is measured anyway is offered`() {
        assertEquals(emptyList<ActionEffect.Metric>(), ActionEffect.metrics("TOP_DRAIN_APP", pro = false))
        assertEquals(listOf(ActionEffect.Metric.MOBILE, ActionEffect.Metric.WIFI), ActionEffect.metrics("BACKGROUND_DATA", pro = false))
        assertEquals(listOf(ActionEffect.Metric.DRAIN, ActionEffect.Metric.DEEP_SLEEP), ActionEffect.metrics("NIGHT", pro = false))
    }
}
