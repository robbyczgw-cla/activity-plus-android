package xyz.activityplus.android.pro

import org.junit.Assert.*
import org.junit.Test

class DeviceIdleParserTest {
    @Test fun sampleWithoutUserSection() {
        assertEquals(emptySet<String>(), DeviceIdleParser.parse("""
          Whitelist (except idle) system apps:
            com.android.vending
          Whitelist system apps:
            com.android.shell
          Whitelist all app ids:
            2000
        """.trimIndent()))
    }
    @Test fun userSectionAndUnrecognisedOutput() {
        assertEquals(setOf("org.example.app"), DeviceIdleParser.parse("Whitelist system apps:\n  com.android.shell\nWhitelist user apps:\n  org.example.app\nWhitelist all app ids:\n  2000"))
        assertNull(DeviceIdleParser.parse("Permission denial"))
        assertNull(DeviceIdleParser.parse("Whitelist system apps:\n  com.android.shell"))
        assertNull(DeviceIdleParser.parse("Whitelist system apps:\nWhitelist user apps:\n  unexpected content"))
    }
}
