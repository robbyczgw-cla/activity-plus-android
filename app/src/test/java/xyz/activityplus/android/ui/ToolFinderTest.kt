package xyz.activityplus.android.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import xyz.activityplus.android.Tab
import xyz.activityplus.android.core.Glance.CardId
import xyz.activityplus.android.ui.screens.AppSort
import xyz.activityplus.android.ui.screens.CardIndex
import xyz.activityplus.android.ui.screens.Screen
import xyz.activityplus.android.ui.screens.matching
import xyz.activityplus.android.ui.screens.toolIndex

class ToolFinderTest : CardTest() {
    @Test fun searchesTitlesAndAliasesAndOpensTheRightFilter() {
        val tools = toolIndex(context)
        assertEquals(Tab.DIAGNOSIS, tools.matching("slow").first().page)
        assertEquals("heat", tools.matching("phone HOT!").first().anchor)
        assertEquals("export", tools.matching("Backup CSV").first().anchor)
        assertEquals(CardId.FORECAST.key, tools.matching("will it last until").first().anchor)
        assertEquals(AppSort.INTERRUPTIONS.name, tools.matching("noisy notifications").first().anchor)
        assertEquals(AppSort.SCREEN.name, tools.matching("screen time").first().anchor)
        assertEquals(tools, tools.matching("   "))
        assertTrue(tools.matching("cable unrelated").isEmpty())
        assertTrue(tools.matching("!!!").isEmpty())
    }

    @Test @Config(qualifiers = "de")
    fun germanSymptomsAndCommonSpellings() {
        val tools = toolIndex(context)
        for (phrase in listOf("Handy heiß", "Handy heiss", "ÜBERHITZT", "uberhitzt")) {
            assertEquals(phrase, "heat", tools.matching(phrase).first().anchor)
        }
        assertEquals(CardId.FORECAST.key, tools.matching("Reicht der Akku bis heute Abend?").first().anchor)
        assertEquals(CardId.CHARGER_TEST.key, tools.matching("Kabel").first().anchor)
        assertEquals(CardId.NIGHT.key, tools.matching("Nacht").first().anchor)
        assertEquals(Tab.STORAGE, tools.matching("Speicher").first().page)
        assertEquals("export", tools.matching("Export").first().anchor)
    }

    @Test fun jumpAccountsForThePageHeaderAndGroupedRowsWithoutComposingThem() {
        val target = CardIndex("goal")
        target.item { error("should never be composed") }
        target.items(listOf(1, 2)) { error("should never be composed") }
        target.rows(listOf(1, 2, 3)) { _, _ -> error("should never be composed") }
        assertNull(target.index)
        target.item(key = "goal") { error("should never be composed") }
        assertEquals(7, target.index)
    }

    @Test @Config(qualifiers = "w360dp-h600dp")
    fun opensTheCardWithoutNeedingToScrollThroughTheWholeList() {
        show {
            Screen(title = "Tools", jumpTo = "goal") {
                items((1..80).toList()) { Text("Item $it") }
                item(key = "goal") { Text("Found") }
                items((81..160).toList()) { Text("Item $it") }
            }
        }
        rule.onNodeWithText("Found").assertIsDisplayed()
    }
}
