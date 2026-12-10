package xyz.activityplus.android.data

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import xyz.activityplus.android.core.NightCheck

/** A store drops its old rows itself: what is past its keeping time, and at most once a day. */
@RunWith(RobolectricTestRunner::class)
class StorePruneTest {
    private val day = 86_400_000L
    private val now = 1_792_000_000_000L
    private lateinit var store: NightStore

    // The store is a process-wide singleton: each test starts from an empty one.
    @Before fun open() {
        store = NightStore.get(RuntimeEnvironment.getApplication())
        store.clear()
    }

    private fun span(end: Long) = NightCheck.Span(end - 3_600_000, end, 0, 3_600_000, 0, 60_000, 0.8, 0.79, null, null, plugged = false)

    private fun kept() = store.spans(0, Long.MAX_VALUE).map { it.endMillis }

    @Test fun dropsOnlyWhatIsPastSixtyDays() {
        store.save(span(now - 61 * day))
        store.save(span(now - 59 * day))
        store.pruneDaily(now)
        assertEquals(listOf(now - 59 * day), kept())
    }

    @Test fun waitsADayBeforeItLooksAgain() {
        store.pruneDaily(now)
        store.save(span(now - 61 * day))
        store.pruneDaily(now + day)
        assertEquals(1, kept().size)
        store.pruneDaily(now + day + 1)
        assertEquals(emptyList<Long>(), kept())
    }
}
