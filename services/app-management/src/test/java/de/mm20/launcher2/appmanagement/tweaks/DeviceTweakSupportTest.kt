package de.mm20.launcher2.appmanagement.tweaks

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceTweakSupportTest {
    @Test
    fun unsupportedHardwareCannotBeEnabledByStoredAndroidValues() = runBlocking {
        val reads = mutableListOf<DeviceTweak>()
        val snapshot = probeTweaks(DeviceTweakHardware(refreshRates = listOf(60f, 90f, 144f))) {
            reads += it
            "null"
        }
        assertEquals(listOf(DeviceTweak.ClockSeconds), reads)
        assertTrue(snapshot.supported.isEmpty())
        assertTrue(snapshot.values.isEmpty())
    }

    @Test
    fun acceptsFractional120HzAndHardwareBackedFeaturesWithUnsetSettings() = runBlocking {
        val snapshot = probeTweaks(
            DeviceTweakHardware(refreshRates = listOf(60f, 119.88f), alwaysOnDisplay = true, mobileData = true)
        ) { null }
        assertEquals(
            setOf(DeviceTweak.AlwaysOnDisplay, DeviceTweak.PeakRefresh120, DeviceTweak.MobileDataAlwaysOn),
            snapshot.supported,
        )
        assertTrue(snapshot.values.isEmpty())
    }

    @Test
    fun oemOnlySettingsRequireARecognizedValueAndReportExplicitOff() = runBlocking {
        val snapshot = probeTweaks(DeviceTweakHardware(callVibration = true, legacySafeVolume = true)) {
            when (it) {
                DeviceTweak.ClockSeconds -> "0\n"
                DeviceTweak.CallVibration -> "unknown"
                DeviceTweak.LegacySafeVolume -> "2"
                else -> error("Not supported")
            }
        }
        assertEquals(setOf(DeviceTweak.ClockSeconds, DeviceTweak.LegacySafeVolume), snapshot.supported)
        assertFalse(snapshot.values.getValue(DeviceTweak.ClockSeconds))
        assertTrue(snapshot.values.getValue(DeviceTweak.LegacySafeVolume))
    }
}
