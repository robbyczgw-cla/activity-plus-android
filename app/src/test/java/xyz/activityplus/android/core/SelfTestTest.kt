package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SelfTestTest {
    @Test fun reportDecisions() {
        assertEquals(SelfTest.State.IMPLAUSIBLE, SelfTest.reportState("data", true, 1, 285078419.0, 6000.0))
        assertEquals(SelfTest.State.UNREADABLE, SelfTest.reportState("garbage", false, 0))
        assertEquals(SelfTest.State.NOT_ALLOWED, SelfTest.reportState("Permission Denial", false, 0))
        assertEquals(SelfTest.State.EMPTY, SelfTest.reportState("", false, 0))
    }

    @Test fun identifiersAreMaskedConsistently() {
        val masked = SelfTest.mask("com.example.app com.example.app:service uid=42,com.example.other user@example.org 192.168.1.2 ::1 serial=abc123", false)
        assertFalse(masked.contains("com.example"))
        assertFalse(masked.contains("example.org"))
        assertFalse(masked.contains("192.168.1.2"))
        assertFalse(masked.contains("abc123"))
        assertFalse(masked.contains("::1"))
        assertEquals("app1 app1", SelfTest.mask("com.example.app com.example.app", false))
    }

    @Test fun crashLinesStayReadable() {
        val line = "Caused by: java.lang.ClassCastException: java.lang.Long cannot be cast to java.lang.Integer"
        assertEquals(line, SelfTest.mask(line, includeApps = false))
        // A class of a known app is that app, not a second one.
        assertEquals(
            "app1 crashed in app1, kotlin.KotlinNullPointerException, seen by app2",
            SelfTest.mask(
                "com.example.app crashed in com.example.app.SyncService, kotlin.KotlinNullPointerException, seen by org.other.Watcher",
                includeApps = false, knownPackages = listOf("com.example.app"),
            ),
        )
    }

    @Test fun `addresses are masked, clock times are not`() {
        val out = SelfTest.mask("at 06.11.2026 23:40:12 from fe80::1 and 2001:db8:0:0:0:0:0:1, ::1 and 192.168.1.4", includeApps = true)
        assertEquals("at 06.11.2026 23:40:12 from [ip] and [ip], [ip] and [ip]", out)
    }
}
