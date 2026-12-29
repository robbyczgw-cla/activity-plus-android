package xyz.activityplus.android.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import xyz.activityplus.android.core.BatteryHealth
import xyz.activityplus.android.core.BatteryState
import xyz.activityplus.android.core.ChargeStatus
import xyz.activityplus.android.core.CpuState
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.MemoryState
import xyz.activityplus.android.core.NetworkState
import xyz.activityplus.android.core.PlugType
import xyz.activityplus.android.core.Snapshot
import xyz.activityplus.android.core.StorageState
import xyz.activityplus.android.core.ThermalState
import xyz.activityplus.android.core.ThermalStatus
import xyz.activityplus.android.core.Transport
import xyz.activityplus.android.data.ColorMode
import xyz.activityplus.android.data.Settings
import xyz.activityplus.android.data.StatusItem
import java.util.Locale

/** The service posts the status notification only when this changes (see MonitorService.onSample). */
class StatusNotificationSignatureTest {
    @Before fun setUp() { Format.locale = Locale.US }

    private fun snapshot(time: Long = 0, level: Double = 0.8, current: Double = -400.0, rx: Double = 0.0, temp: Double = 30.0) = Snapshot(
        timeMillis = time,
        battery = BatteryState(
            levelFraction = level, status = ChargeStatus.DISCHARGING, plug = PlugType.NONE, health = BatteryHealth.GOOD,
            temperatureC = temp, voltageV = 4.0, currentMa = current, chargeMah = null, estimatedFullMah = null, designMah = null,
            cycleCount = null, adapterMaxWatts = null, chargeTimeRemainingSeconds = null, technology = null,
        ),
        memory = MemoryState(8_000_000_000, 3_000_000_000, 500_000_000, false, 0, 0, 0),
        storage = StorageState(100_000_000_000, 40_000_000_000),
        network = NetworkState(rx, 0.0, Transport.WIFI, false, null, null, null, null, null, null, false, emptyList()),
        cpu = CpuState(emptyList()),
        thermal = ThermalState(ThermalStatus.NONE, null, emptyList()),
        screenOn = true, powerSave = false, uptimeSeconds = 100, foregroundPackage = null,
    )

    private val settings = Settings(items = listOf(StatusItem.POWER, StatusItem.TEMPERATURE, StatusItem.BATTERY))

    @Test fun sameRoundedValuesMeanNoNewPost() {
        // Another second, a hair more current: the same text on the notification.
        val a = StatusNotification.signature(snapshot(time = 1000, current = -400.0), settings, "Maps")
        val b = StatusNotification.signature(snapshot(time = 6000, current = -400.2), settings, "Maps")
        assertEquals(a, b)
    }

    @Test fun anyVisibleChangePosts() {
        val base = StatusNotification.signature(snapshot(), settings, "Maps")
        assertNotEquals(base, StatusNotification.signature(snapshot(level = 0.79), settings, "Maps"))
        assertNotEquals(base, StatusNotification.signature(snapshot(temp = 31.0), settings, "Maps"))
        assertNotEquals(base, StatusNotification.signature(snapshot(current = -900.0), settings, "Maps"))
        assertNotEquals(base, StatusNotification.signature(snapshot(), settings, "Chrome"))
        assertNotEquals(base, StatusNotification.signature(snapshot(), settings.copy(items = listOf(StatusItem.BATTERY)), "Maps"))
        assertNotEquals(base, StatusNotification.signature(snapshot(), settings.copy(iconItem = StatusItem.BATTERY), "Maps"))
    }

    @Test fun theAppLineOnlyCountsWhenItIsShown() {
        val off = settings.copy(appLine = false, iconItem = StatusItem.BATTERY, items = listOf(StatusItem.BATTERY))
        val content = StatusNotification.signature(snapshot(), off, "Maps")
        assertNull(content.foregroundLabel)
        assertNull(content.power)
        assertEquals(content, StatusNotification.signature(snapshot(current = -800.0), off, "Chrome"))
    }

    @Test fun preparedValuesCarryTextAndColorForBothLayouts() {
        val items = listOf(StatusItem.BATTERY, StatusItem.TEMPERATURE, StatusItem.POWER, StatusItem.CLOCK, StatusItem.VOLTAGE)
        val content = StatusNotification.signature(snapshot(), settings.copy(items = items), "Maps")
        assertEquals("1.6" to "W", content.icon)
        assertEquals(items, content.values.map { it.item })
        assertEquals(listOf("80 %", "30 °C", "1.60 W", "–", "4.00 V"), content.values.map { it.text })
        assertEquals("Maps", content.foregroundLabel)
        assertEquals(StatusNotification.Power(drawing = true, text = "1.60 W"), content.power)
        assertNotEquals(content, StatusNotification.signature(snapshot(), settings.copy(items = items, colorMode = ColorMode.MONO), "Maps"))
    }

    @Test fun footerDirectionAloneCanRequireAnUpdate() {
        val battery = settings.copy(iconItem = StatusItem.BATTERY, items = listOf(StatusItem.BATTERY))
        val draw = StatusNotification.signature(snapshot(), battery, null)
        val charge = StatusNotification.signature(snapshot(current = 400.0), battery, null)
        assertNotEquals(draw, charge)
        assertEquals(draw.copy(power = StatusNotification.Power(drawing = false, text = "1.60 W")), charge)
    }

    @Test fun changesOutsideTheEightVisibleCellsDoNotRequireAnUpdate() {
        val items = List(8) { StatusItem.BATTERY }
        val eight = StatusNotification.signature(snapshot(), settings.copy(items = items), null)
        assertEquals(eight, StatusNotification.signature(snapshot(), settings.copy(items = items + StatusItem.NETWORK), null))
    }
}
