package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CrashLogTest {
    private val trace = "java.lang.IllegalStateException: no row for com.example.app\n" +
        "\tat xyz.activityplus.android.ui.screens.ScheduleCardsKt.PlanRow(ScheduleCards.kt:233)\n" +
        "Caused by: java.lang.RuntimeException: com.example.app\n\t... 12 more"

    @Test fun `code locations stay readable, messages are masked`() {
        val shared = CrashLog.forShare(trace) { it.replace("com.example.app", "app1") }
        assertEquals(
            "java.lang.IllegalStateException: no row for app1\n" +
                "\tat xyz.activityplus.android.ui.screens.ScheduleCardsKt.PlanRow(ScheduleCards.kt:233)\n" +
                "Caused by: java.lang.RuntimeException: app1\n\t... 12 more",
            shared,
        )
    }

    @Test fun `the headline is the short exception name and its message`() {
        assertEquals("IllegalStateException: no row for com.example.app", CrashLog.Crash(0, "main", trace).headline)
    }
}
