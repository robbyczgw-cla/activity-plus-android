package xyz.activityplus.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import xyz.activityplus.android.pro.BackgroundDelta
import java.time.ZoneId

/** The battery report's unit is confirmed by two reports and applied to the stored history exactly once. */
@RunWith(RobolectricTestRunner::class)
class BackgroundStoreUnitTest {
    private val zone = ZoneId.of("UTC")
    private lateinit var store: BackgroundStore

    // The store is a process-wide singleton: each test starts from an empty one.
    @Before fun open() {
        store = BackgroundStore.get(RuntimeEnvironment.getApplication())
        store.clear()
    }

    private fun saveDay(mah: Double) {
        val t = 1_792_000_000_000L
        val interval = BackgroundDelta.Interval(t - 3_600_000, t, false, listOf(BackgroundDelta.Usage("a.app", mah, 0, 0)), 0.0)
        store.save(BackgroundDelta.Snapshot(t, 3_600_000, null, emptyMap(), 0.0), interval, zone)
    }

    @Test fun oneReportDoesNotConfirmTwoDo() {
        assertNull(store.noteUnit(3_600_000.0))
        assertEquals(3_600_000.0, store.noteUnit(3_600_000.0)!!, 0.0)
        // A different reading later starts over, the confirmed unit stays until two agree on another.
        assertEquals(3_600_000.0, store.noteUnit(1_000.0)!!, 0.0)
        assertEquals(1_000.0, store.noteUnit(1_000.0)!!, 0.0)
    }

    @Test fun nothingDetectedChangesNothing() {
        assertNull(store.noteUnit(null))
        assertNull(store.confirmedUnit())
    }

    @Test fun theHistoryIsConvertedOnceNoMatterHowOftenOrFromWhere() {
        saveDay(285_078_419.0)
        store.applyUnit(3_600_000.0)
        store.applyUnit(3_600_000.0) // a second reading, or "Measure now" at the same time
        assertEquals(285_078_419.0 / 3_600_000.0, store.maxDayMah(), 1e-6)
        assertNull(store.lastSnapshot())
    }

    @Test fun rowsStoredBeforeTheUnitWasConfirmedAreConvertedWhenItIs() {
        // As the sampler does it: note, apply, save. One report confirms nothing, so its rows stay as reported.
        assertNull(store.noteUnit(3_600_000.0))
        store.applyUnit(1.0)
        saveDay(285_078_419.0)
        // The second report confirms the unit: the day and the base of the next difference are brought into it.
        assertEquals(3_600_000.0, store.noteUnit(3_600_000.0)!!, 0.0)
        store.applyUnit(3_600_000.0)
        assertEquals(285_078_419.0 / 3_600_000.0, store.maxDayMah(), 1e-6)
        assertNull(store.lastSnapshot())
        // Every later reading leaves it alone.
        store.noteUnit(3_600_000.0)
        store.applyUnit(3_600_000.0)
        assertEquals(285_078_419.0 / 3_600_000.0, store.maxDayMah(), 1e-6)
    }

    @Test fun importedDaysAreNotConvertedWithThePhonesOwn() {
        // A new phone: the old phone's history is imported (mAh) before this phone's unit is known.
        store.writableDatabase.execSQL("INSERT INTO days(day, pkg, mah, cpu_ms, wakelock_ms) VALUES('2026-09-30', 'a.app', 12.0, 0, 0)")
        store.noteImportedDays("2026-09-30")
        assertNull(store.noteUnit(3_600_000.0))
        store.applyUnit(1.0)
        saveDay(285_078_419.0) // 14 October, as this phone reports it
        store.noteUnit(3_600_000.0)
        store.applyUnit(3_600_000.0)
        assertEquals(12.0, store.day("2026-09-30").single().mah, 1e-9)
        assertEquals(285_078_419.0 / 3_600_000.0, store.day("2026-10-14").single().mah, 1e-6)
    }

    @Test fun anImportIntoAStoreWithAKnownUnitNeedsNoMark() {
        store.noteUnit(1.0)
        store.noteUnit(1.0)
        store.noteImportedDays("2026-09-30")
        assertNull(store.meta(BackgroundStore.META_IMPORTED_UNTIL))
    }

    @Test fun aStoreFromBeforeTheRecordIsInItsConfirmedUnit() {
        // 0.6.2 saved its unit and converted the rows, without a record of the latter.
        store.setMeta(BackgroundStore.META_UNIT_SCALE, "3600000.0")
        saveDay(79.0)
        store.noteUnit(3_600_000.0)
        store.applyUnit(3_600_000.0)
        assertEquals(79.0, store.maxDayMah(), 1e-9)
        // Two reports agree on another unit: converted by the ratio to the old one, not from scratch.
        store.noteUnit(3_600.0)
        store.applyUnit(3_600_000.0)
        assertEquals(3_600.0, store.noteUnit(3_600.0)!!, 0.0)
        store.applyUnit(3_600.0)
        assertEquals(79_000.0, store.maxDayMah(), 1e-6)
    }

    @Test fun aLaterCorrectionConvertsByTheRatioOnly() {
        saveDay(3_600_000.0)
        store.applyUnit(3_600.0) // a wrong unit, later corrected
        store.applyUnit(3_600_000.0)
        assertEquals(1.0, store.maxDayMah(), 1e-9)
    }
}
