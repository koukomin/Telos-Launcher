package de.mm20.launcher2.ui.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPowerToolsTest {

    @Test
    fun computeChargingWatts_calculatesPowerAccurately() {
        // 4200 mV * 3000000 uA = 12.6 W
        assertEquals(12.6, SystemPowerTools.computeChargingWatts(4200, 3_000_000), 0.01)
        assertEquals(0.0, SystemPowerTools.computeChargingWatts(0, 1_000_000), 0.001)
    }

    @Test
    fun classifyThermalState_mapsTemperatureRanges() {
        assertEquals(ThermalLevel.Cool, SystemPowerTools.classifyThermalState(32.5f))
        assertEquals(ThermalLevel.Warm, SystemPowerTools.classifyThermalState(38.0f))
        assertEquals(ThermalLevel.Hot, SystemPowerTools.classifyThermalState(43.0f))
        assertEquals(ThermalLevel.Critical, SystemPowerTools.classifyThermalState(46.5f))
    }

    @Test
    fun shouldTriggerChargeLimitAlert_respectsChargingAndThreshold() {
        assertTrue(SystemPowerTools.shouldTriggerChargeLimitAlert(82, isCharging = true, limitPct = 80))
        assertFalse(SystemPowerTools.shouldTriggerChargeLimitAlert(79, isCharging = true, limitPct = 80))
        assertFalse(SystemPowerTools.shouldTriggerChargeLimitAlert(85, isCharging = false, limitPct = 80))
    }

    @Test
    fun parseLogcatLine_extractsThreadtimeFields() {
        val line = "12-25 20:58:01.123  1234  5678 E TelosShell: Permission denied"
        val entry = SystemPowerTools.parseLogcatLine(line)
        assertNotNull(entry)
        assertEquals('E', entry!!.level)
        assertEquals("TelosShell", entry.tag)
        assertEquals("Permission denied", entry.message)
    }

    @Test
    fun formatDeviceSpecsSummary_includesCoreFields() {
        val summary = SystemPowerTools.formatDeviceSpecsSummary(
            manufacturer = "OnePlus",
            model = "CPH2581",
            androidVersion = "15",
            sdkInt = 35,
            abis = listOf("arm64-v8a"),
            kernel = "6.1.75",
        )
        assertTrue(summary.contains("OnePlus CPH2581"))
        assertTrue(summary.contains("API 35"))
        assertTrue(summary.contains("arm64-v8a"))
    }
}
