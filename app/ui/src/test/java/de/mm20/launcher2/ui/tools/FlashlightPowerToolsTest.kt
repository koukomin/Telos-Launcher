package de.mm20.launcher2.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashlightPowerToolsTest {

    @Test
    fun evaluateBatteryHealth_throttlesOnLowBatteryOrOverheat() {
        val normal = FlashlightPowerTools.evaluateBatteryHealth(percent = 75, tempTenthsC = 320)
        assertFalse(normal.shouldThrottle)
        assertEquals(32.0f, normal.temperatureC, 0.01f)

        val lowBattery = FlashlightPowerTools.evaluateBatteryHealth(percent = 8, tempTenthsC = 300)
        assertTrue(lowBattery.shouldThrottle)

        val hot = FlashlightPowerTools.evaluateBatteryHealth(percent = 80, tempTenthsC = 465)
        assertTrue(hot.shouldThrottle)
    }

    @Test
    fun formatTimerLabel_formatsOffAndMinutes() {
        assertEquals("Off", FlashlightPowerTools.formatTimerLabel(0))
        assertEquals("15m", FlashlightPowerTools.formatTimerLabel(15))
    }
}
