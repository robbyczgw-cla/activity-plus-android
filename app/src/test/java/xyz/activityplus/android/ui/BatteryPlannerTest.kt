package xyz.activityplus.android.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Forecast
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.PlugType
import xyz.activityplus.android.ui.Fixtures.NOW
import xyz.activityplus.android.ui.Fixtures.battery
import xyz.activityplus.android.ui.screens.BatteryPlanner

class BatteryPlannerTest : CardTest() {
    @Test fun reserveCanBeChangedEvenWithoutAnEstimate() {
        show { BatteryPlanner(battery(level = .25), null, NOW) }
        shown(str(R.string.planner_title))
        absent(str(R.string.planner_current))
        absent(str(R.string.planner_pattern))
        absent(str(R.string.planner_charge))
        rule.onNodeWithText(Format.percent(.30)).performClick()
        shown(str(R.string.planner_charge))
        rule.onNodeWithText(Format.percent(.10)).performClick()
        absent(str(R.string.planner_charge))
    }

    @Test fun instantaneousEstimateSaysWhatItAssumes() {
        show { BatteryPlanner(battery(currentMa = -500.0, designMah = 4000.0), null, NOW) }
        shown(str(R.string.planner_current))
        absent(str(R.string.planner_pattern))
    }

    @Test fun learnedEstimateSaysWhatItAssumes() {
        val rates = List(24) { 2.0 }
        val profile = Forecast.Profile(rates, rates, rates, 2.0, 100000.0)
        show { BatteryPlanner(battery(), profile, NOW) }
        shown(str(R.string.planner_pattern))
        absent(str(R.string.planner_current))
    }

    @Test fun noDrainPlanOnTheCharger() {
        show { BatteryPlanner(battery(plug = PlugType.USB), null, NOW) }
        absent(str(R.string.planner_title))
    }
}
