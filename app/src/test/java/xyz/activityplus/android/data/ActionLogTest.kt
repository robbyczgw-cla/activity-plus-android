package xyz.activityplus.android.data

import android.content.ContentValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import xyz.activityplus.android.core.ActionEffect

/** A tracked action is either still tracked or finished with its comparison, whatever version wrote the row. */
@RunWith(RobolectricTestRunner::class)
class ActionLogTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var log: ActionLog

    // The log is a process-wide singleton: each test starts from an empty one.
    @Before fun open() {
        log = ActionLog.get(context)
        log.clear()
    }

    private val saved = """{"updated":false,"values":{"WIFI":{"before":10.0,"after":2.0,"outcome":"BETTER"}}}"""

    @Test fun anActionIsTrackedUntilItsComparisonIsSaved() {
        val id = log.add("a.app", "BACKGROUND_DATA", listOf("WIFI"))
        assertTrue(log.isTracking("a.app", "BACKGROUND_DATA"))
        assertNull(log.all().single().result)

        log.finish(id, saved)
        // Finished: the same advice may be tracked again.
        assertFalse(log.isTracking("a.app", "BACKGROUND_DATA"))
        assertEquals(saved, log.all().single().result)
    }

    @Test fun aRowThatIsStillTrackedHasNoResultEvenIfOneWasWritten() {
        val id = log.add("a.app", "BACKGROUND_DATA", listOf("WIFI"))
        log.writableDatabase.update("actions", ContentValues().apply { put("result", saved) }, "id = ?", arrayOf(id.toString()))
        assertNull(log.all().single().result)
        assertTrue(log.isTracking("a.app", "BACKGROUND_DATA"))
    }

    @Test fun aFinishedComparisonIsReadBackAndNotComputedAgain() {
        val id = log.add("a.app", "BACKGROUND_DATA", listOf("WIFI"), now = System.currentTimeMillis() - 40L * 86_400_000)
        log.finish(id, saved)
        val c = ActionLoader.load(context).single()
        assertEquals(mapOf(ActionEffect.Metric.WIFI to ActionEffect.Result.Compared(10.0, 2.0, ActionEffect.Outcome.BETTER)), c.results)
    }

    @Test fun aMetricOfAnotherVersionDoesNotSendAFinishedActionBackToWaiting() {
        val id = log.add("a.app", "BACKGROUND_DATA", listOf("WIFI", "LATER_METRIC"), now = System.currentTimeMillis() - 40L * 86_400_000)
        log.finish(id, saved)
        val c = ActionLoader.load(context).single()
        assertEquals(setOf(ActionEffect.Metric.WIFI), c.results.keys)
        assertTrue(c.results.values.single() is ActionEffect.Result.Compared)
    }
}
