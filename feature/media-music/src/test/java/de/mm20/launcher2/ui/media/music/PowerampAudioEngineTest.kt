package de.mm20.launcher2.ui.media.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerampAudioEngineTest {

    @Test
    fun builtInPresets_allHave10Bands() {
        assertTrue(PowerampAudioEngine.BUILT_IN_PRESETS.size >= 8)
        PowerampAudioEngine.BUILT_IN_PRESETS.forEach { preset ->
            assertEquals(10, preset.bandsDb.size)
        }
    }

    @Test
    fun parseAutoEqProfile_parsesPeakAndShelfFilters() {
        val sample = """
            Preamp: -6.2 dB
            Filter 1: ON LSC Fc 105 Hz Gain 4.5 dB Q 0.70
            Filter 2: ON PK Fc 1250 Hz Gain -2.3 dB Q 2.10
            Filter 3: ON HSC Fc 8000 Hz Gain 3.0 dB Q 0.71
        """.trimIndent()
        val bands = PowerampAudioEngine.parseAutoEqProfile(sample)
        assertEquals(3, bands.size)
        assertEquals(ParametricFilterType.LOW_SHELF, bands[0].type)
        assertEquals(105f, bands[0].frequencyHz, 0.01f)
        assertEquals(4.5f, bands[0].gainDb, 0.01f)
        assertEquals(ParametricFilterType.PEAK, bands[1].type)
        assertEquals(-2.3f, bands[1].gainDb, 0.01f)
        assertEquals(ParametricFilterType.HIGH_SHELF, bands[2].type)
    }
}
