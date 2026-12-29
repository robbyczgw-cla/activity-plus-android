package xyz.activityplus.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import xyz.activityplus.android.core.BatterySession
import xyz.activityplus.android.ui.Fixtures

@RunWith(RobolectricTestRunner::class)
class HistoryMinuteTest {
    private val snapshot = Fixtures.snapshot()
    private val day = "2025-10-09"
    private val next = "2025-10-10"
    private val session = BatterySession(
        false, snapshot.timeMillis - 60_000L, snapshot.timeMillis, 0.61, 0.60, 10.0, 900.0, 40.0, 20.0, 30.0,
    )

    @Test fun oneCommitIncludesNewAndExistingPackagesAcrossMidnight() {
        HistoryStore(RuntimeEnvironment.getApplication()).use { store ->
            store.clear()
            store.addEnergy(day, mapOf("maps" to (2.0 to 10.0)))
            store.saveMinute(
                snapshot, -800.0, session, mapOf(
                    day to mapOf("maps" to (1.0 to 5.0), "mail" to (1.0 to 2.0)),
                    next to mapOf("maps" to (4.0 to 12.0)),
                )
            )
            assertEquals(-800.0, store.samples(0).single().powerMw!!, 0.0)
            assertEquals(session, store.sessions().single())
            assertEquals(
                listOf(HistoryStore.AppEnergy("maps", 3.0, 15.0), HistoryStore.AppEnergy("mail", 1.0, 2.0)),
                store.energy(day, day),
            )
            assertEquals(HistoryStore.AppEnergy("maps", 4.0, 12.0), store.energy(next, next).single())
        }
    }

    @Test fun finalWriteFailureRollsBackTheWholeMinute() {
        HistoryStore(RuntimeEnvironment.getApplication()).use { store ->
            store.clear()
            store.addEnergy(day, mapOf("maps" to (2.0 to 10.0)))
            store.writableDatabase.execSQL(
                "CREATE TEMP TRIGGER fail_write BEFORE INSERT ON app_energy BEGIN SELECT RAISE(ABORT, 'failed write'); END"
            )
            val result = runCatching {
                store.saveMinute(snapshot, null, session, mapOf(day to mapOf("maps" to (1.0 to 5.0), "mail" to (1.0 to 2.0))))
            }
            assertTrue(result.isFailure)
            assertTrue(store.samples(0).isEmpty())
            assertTrue(store.sessions().isEmpty())
            assertEquals(HistoryStore.AppEnergy("maps", 2.0, 10.0), store.energy(day, day).single())
        }
    }
}
