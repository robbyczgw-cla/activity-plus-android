package xyz.activityplus.android.pro

import org.junit.Assert.*
import org.junit.Test
import xyz.activityplus.android.BuildConfig

class GrantSetupTest {
    @Test fun grantAllowlistIsExact() {
        val expected = (ProShell.COMPUTER_GRANTS + ProShell.EXTRA_GRANTS).map { "pm grant ${BuildConfig.APPLICATION_ID} $it" }.toSet()
        val grants = ShellService.ALLOWED.filter { it.startsWith("pm grant") }.toSet()
        assertEquals(expected, grants)
        val valid = expected.first()
        listOf(valid.replace(BuildConfig.APPLICATION_ID, "other.package"), valid + "; id", valid + " && id", " $valid", "$valid ", valid.replace("pm grant", "pm  grant"), "pm grant ${BuildConfig.APPLICATION_ID} android.permission.CAMERA").forEach {
            assertFalse(it in ShellService.ALLOWED)
        }
    }

    @Test fun resultsReflectEachPermissionCheck() {
        val permissions = listOf("one", "two", "three")
        assertEquals(mapOf("one" to true, "two" to false, "three" to true), ProShell.grantResults(permissions) { it != "two" })
    }
}
