package xyz.activityplus.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.GraphicsMode
import xyz.activityplus.android.R
import xyz.activityplus.android.ui.screens.WelcomeContent

@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnboardingScreenTest : CardTest() {
    @Test fun startIsReachableWithoutScrollingOrGrantingAnythingOnAShortScreen() {
        var started: Boolean? = null
        show {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                Box(Modifier.size(320.dp, 280.dp)) {
                    WelcomeContent(true, false, false, {}, {}, {}) { started = it }
                }
            }
        }
        rule.onNodeWithText(str(R.string.onb_start)).assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(true, started) }
    }

    @Test fun choosingForegroundOnlySkipsNotificationsAndKeepsUsageAccessOptional() {
        var started: Boolean? = null
        show { WelcomeContent(true, false, false, {}, {}, {}) { started = it } }
        rule.onNodeWithText(str(R.string.welcome_record)).assertIsOn().performClick().assertIsOff()
        shown(str(R.string.welcome_record_off))
        shown(str(R.string.access_button))
        absent(str(R.string.onb_notif_button))
        rule.onNodeWithText(str(R.string.onb_start)).performClick()
        rule.runOnIdle { assertEquals(false, started) }
    }

    @Test fun afterDenialTheNextTapOpensSettings() {
        var prompts = 0
        var settings = 0
        show {
            Box(Modifier.size(340.dp, 400.dp)) {
                WelcomeContent(true, false, false, {}, { prompts++ }, { settings++ }) {}
            }
        }
        rule.onNodeWithText(str(R.string.onb_notif_button)).performScrollTo().performClick()
        rule.onNodeWithText(str(R.string.es_notifications_open)).performScrollTo().performClick()
        rule.runOnIdle {
            assertEquals(1, prompts)
            assertEquals(1, settings)
        }
    }

    @Test fun grantedPermissionsHaveTextAndNoRequestButton() {
        show { WelcomeContent(true, true, true, {}, {}, {}) {} }
        rule.onAllNodesWithText(str(R.string.welcome_granted)).assertCountEquals(2)
        absent(str(R.string.access_button))
        absent(str(R.string.onb_notif_button))
    }
}
