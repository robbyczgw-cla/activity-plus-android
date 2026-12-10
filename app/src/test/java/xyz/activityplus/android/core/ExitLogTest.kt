package xyz.activityplus.android.core

import org.junit.Assert.*
import org.junit.Test

class ExitLogTest {
    private fun exit(reason: Int, importance: Int = 100, description: String = "") = ExitLog.Exit("app", 1, 1, reason, importance, description)
    @Test fun classification() {
        listOf(4, 5, 6, 7, 9).forEach { assertEquals(ExitLog.Category.PROBLEM, ExitLog.classify(exit(it, 400))) }
        assertEquals(ExitLog.Category.NORMAL, ExitLog.classify(exit(3, 400)))
        assertEquals(ExitLog.Category.SYSTEM, ExitLog.classify(exit(3, 100)))
        listOf(1, 8, 10, 11, 12, 15, 16).forEach { assertEquals(ExitLog.Category.NORMAL, ExitLog.classify(exit(it))) }
        assertEquals(ExitLog.Category.NORMAL, ExitLog.classify(exit(13, description = "[TOO MANY EMPTY PROCS]")))
        assertEquals(ExitLog.Category.NORMAL, ExitLog.classify(exit(13, description = "[ISOLATED NOT NEEDED]")))
        assertEquals(ExitLog.Category.SYSTEM, ExitLog.classify(exit(13, description = "vendor")))
        assertEquals(ExitLog.Category.NORMAL, ExitLog.classify(exit(2, 400)))
        assertEquals(ExitLog.Category.SYSTEM, ExitLog.classify(exit(14, 125)))
    }
    @Test fun repeatedOnlyCrashesAndAnrs() {
        assertFalse(ExitLog.repeated(listOf(exit(4), exit(6), exit(3))))
        assertTrue(ExitLog.repeated(listOf(exit(4), exit(5), exit(6))))
    }
}
