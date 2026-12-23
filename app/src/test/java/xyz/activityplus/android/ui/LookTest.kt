package xyz.activityplus.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.GraphicsMode
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.LevelRing
import xyz.activityplus.android.ui.components.ScrollChips
import xyz.activityplus.android.ui.components.Segmented
import xyz.activityplus.android.ui.components.StatLine
import xyz.activityplus.android.ui.components.TileHeader
import xyz.activityplus.android.ui.theme.Metric

/** The shared building blocks: what is selected, what a screen reader gets, and that nothing is cut or padded. Native graphics: without them every letter is 1 px wide. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookTest : CardTest() {
    @Test fun theRangeSwitchHoldsOneChoiceAndSaysWhich() {
        show {
            var on by remember { mutableStateOf("24 h") }
            Segmented(listOf("12 h", "24 h", "7 d"), on, { it }) { on = it }
        }
        rule.onNodeWithText("24 h").assertIsSelected()
        rule.onNodeWithText("7 d").performClick()
        rule.onNodeWithText("7 d").assertIsSelected()
        rule.onNodeWithText("24 h").assertIsNotSelected()
    }

    @Test fun aPillPastTheEdgeCanBeReachedAndChosen() {
        val names = (1..12).map { "Filter $it" }
        show {
            var on by remember { mutableStateOf(names[0]) }
            ScrollChips(names, on, { it }) { on = it }
        }
        rule.onNodeWithText("Filter 12").performScrollTo().performClick()
        rule.onNodeWithText("Filter 12").assertIsSelected().assertIsDisplayed()
    }

    @Test fun theRingIsOneProgressValueNotAlsoItsText() {
        show { LevelRing(0.39, Metric.Energy, "Charge") { Text("39 %") } }
        val node = rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.39f, 0f..1f)))
        node.assertIsDisplayed()
        assertEquals(listOf("Charge"), node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
        rule.onAllNodesWithText("39 %").assertCountEquals(0)
    }

    /** The overview's cards ask for their height first; the answer used to count lines that never wrapped. */
    @Test fun aCardInARowIsNoTallerThanItsContent() {
        val content: @androidx.compose.runtime.Composable () -> Unit = {
            Card {
                CardHeader("Memory", Metric.Memory, Icons.Outlined.Memory, "now")
                TileHeader("Memory", Metric.Memory, Icons.Outlined.Memory, "of 8 GB")
                StatLine("Available", "1.36 GB")
                StatLine("Compressed", "603 MB")
            }
        }
        show {
            Column {
                Box(Modifier.width(190.dp).testTag("plain")) { content() }
                Box(Modifier.width(190.dp).height(IntrinsicSize.Max).testTag("asked")) { content() }
            }
        }
        fun height(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { (it.bottom - it.top).value }
        assertEquals(height("plain"), height("asked"), 1f)
    }

    @Test fun aLongTitleGoesBelowTheIconInsteadOfBeingCut() {
        show {
            Column {
                Box(Modifier.width(150.dp).testTag("short")) { TileHeader("RAM", Metric.Memory, Icons.Outlined.Memory, "8 GB") }
                Box(Modifier.width(150.dp).testTag("long")) { TileHeader("Arbeitsspeicher und mehr", Metric.Memory, Icons.Outlined.Memory, "8 GB") }
            }
        }
        fun height(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue(height("long") > height("short") + 30.dp)
        rule.onNodeWithText("Arbeitsspeicher und mehr", substring = true).assertIsDisplayed()
    }
}
