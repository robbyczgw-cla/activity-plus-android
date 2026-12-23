package xyz.activityplus.android.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** An update of Activity+ must keep the history: 0.7 wrote version 1 of updates.db, without time on screen. */
@RunWith(RobolectricTestRunner::class)
class UpdateLogTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun aDatabaseOfVersionOneKeepsItsDaysAndGetsTimeOnScreen() {
        val file = context.getDatabasePath("updates.db")
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE updates(pkg TEXT NOT NULL, ts INTEGER NOT NULL, old_name TEXT, old_code INTEGER, new_name TEXT, new_code INTEGER NOT NULL, PRIMARY KEY(pkg, ts))")
            db.execSQL("CREATE TABLE known(pkg TEXT PRIMARY KEY, version_name TEXT, version_code INTEGER NOT NULL, first_install INTEGER NOT NULL, last_update INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE net_days(day TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE net(day TEXT NOT NULL, pkg TEXT NOT NULL, wifi INTEGER NOT NULL, mobile INTEGER NOT NULL, PRIMARY KEY(day, pkg))")
            db.execSQL("INSERT INTO net_days VALUES('2026-12-01')")
            db.execSQL("INSERT INTO net VALUES('2026-12-01', 'a.app', 10, 20)")
            db.version = 1
        }
        val log = UpdateLog.get(context)
        assertEquals(10L to 20L, log.netByDay("2026-12-01", "2026-12-01").getValue("a.app").getValue("2026-12-01"))
        assertTrue(log.screenDays("2026-12-01", "2026-12-31").isEmpty())

        log.saveScreenDay("2026-12-02", mapOf("a.app" to 600L, "never.opened" to 0L))
        assertEquals(setOf("2026-12-02"), log.screenDays("2026-12-01", "2026-12-31"))
        assertEquals(mapOf("a.app" to mapOf("2026-12-02" to 600L)), log.screenByDay("2026-12-01", "2026-12-31"))

        log.prune(System.currentTimeMillis(), "2026-12-03")
        assertTrue(log.screenDays("2026-12-01", "2026-12-31").isEmpty())
        log.clear()
    }
}
