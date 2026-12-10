package xyz.activityplus.android.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.ui.screens.LoadNote
import xyz.activityplus.android.ui.screens.UnreadCard
import xyz.activityplus.android.ui.theme.Metric
import java.util.concurrent.atomic.AtomicInteger

/** A value on screen stays while it is read again; only reading something else starts from "Loading…". */
class LoadedTest : CardTest() {

    @Test fun onlyAFirstReadingCanEndAsFailed() {
        assertEquals(Loaded.Failed, Loaded.Loading.after(Loaded.Failed))
        assertEquals(Loaded.Value(1), Loaded.Value(1).after(Loaded.Failed))
        assertEquals(Loaded.Value(2), Loaded.Value(1).after(Loaded.Value(2)))
        assertEquals(Loaded.Value(2), Loaded.Failed.after(Loaded.Value(2)))
    }

    @Test fun mapKeepsLoadingAndFailedApart() {
        assertEquals(Loaded.Value("1"), Loaded.Value(1).map { it.toString() })
        assertEquals(Loaded.Loading, (Loaded.Loading as Loaded<Int>).map { it.toString() })
        assertEquals(Loaded.Failed, (Loaded.Failed as Loaded<Int>).map { it.toString() })
    }

    @Test fun aCardWhoseDataCouldNotBeReadKeepsItsHeadingAndSaysSo() {
        show { UnreadCard(Loaded.Failed, "Wakeups", Metric.Energy) }
        shown("Wakeups")
        shown(str(R.string.fix063_read_failed))
    }

    @Test fun aCardWhoseDataStillLoadsDoesNotFlashANote() {
        show { UnreadCard(Loaded.Loading, "Wakeups", Metric.Energy) }
        absent("Wakeups")
        absent(str(R.string.loading))
    }

    /** Shows what a view would: the value, or the note in its place. */
    private fun showReading(key: () -> Int, refresh: () -> Int, block: suspend (call: Int) -> String) {
        val calls = AtomicInteger()
        show {
            val result = rememberLoadedResult(key(), refresh = refresh()) { block(calls.incrementAndGet()) }
            if (result is Loaded.Value) Text(result.value) else LoadNote(result)
        }
    }

    @Test fun aRefreshKeepsTheValueUntilTheNewOneIsThere() {
        var refresh by mutableIntStateOf(0)
        val second = CompletableDeferred<String>()
        showReading({ 0 }, { refresh }) { call -> if (call == 1) "first" else second.await() }
        waitShown("first")

        refresh++
        rule.waitForIdle()
        shown("first")
        absent(str(R.string.loading))

        second.complete("second")
        waitShown("second")
        absent("first")
    }

    @Test fun aFailedRefreshKeepsTheValue() {
        var refresh by mutableIntStateOf(0)
        val failed = CompletableDeferred<Unit>()
        showReading({ 0 }, { refresh }) { call ->
            if (call == 1) "first" else {
                failed.complete(Unit)
                error("store gone")
            }
        }
        waitShown("first")

        refresh++
        rule.waitForIdle()
        rule.waitUntil(10_000) { failed.isCompleted }
        rule.waitForIdle()
        shown("first")
        absent(str(R.string.fix063_read_failed))
    }

    @Test fun readingSomethingElseDropsTheOldValue() {
        var key by mutableIntStateOf(0)
        val second = CompletableDeferred<String>()
        showReading({ key }, { 0 }) { call -> if (call == 1) "first" else second.await() }
        waitShown("first")

        key++
        rule.waitForIdle()
        absent("first")
        shown(str(R.string.loading))

        second.complete("second")
        waitShown("second")
    }

    @Test fun aFailedFirstReadingSaysSoInsteadOfLoadingForGood() {
        showReading({ 0 }, { 0 }) { error("store gone") }
        waitShown(str(R.string.fix063_read_failed))
        absent(str(R.string.loading))
    }

    @Test fun aFailedReadingIsReadAgainOnRefresh() {
        var refresh by mutableStateOf(0)
        showReading({ 0 }, { refresh }) { call -> if (call == 1) error("store gone") else "second" }
        waitShown(str(R.string.fix063_read_failed))

        refresh++
        waitShown("second")
    }
}
