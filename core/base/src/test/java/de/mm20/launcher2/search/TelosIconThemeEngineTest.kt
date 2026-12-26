package de.mm20.launcher2.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelosIconThemeEngineTest {

    @Test
    fun resolveColors_switchesBetweenLightGradientAndDarkObsidian() {
        val palette = TelosIconThemeEngine.paletteForDomain("telos_weather_app")

        val light = TelosIconThemeEngine.resolveColors(
            palette = palette,
            style = TelosIconStyle.AUTO_DUAL,
            isSystemDark = false,
        )
        assertFalse(light.isDarkPlate)
        assertEquals(0xFFFFFFFF.toInt(), light.foregroundTintArgb)
        assertEquals(palette.lightStartArgb, light.backgroundStartArgb)

        val dark = TelosIconThemeEngine.resolveColors(
            palette = palette,
            style = TelosIconStyle.AUTO_DUAL,
            isSystemDark = true,
        )
        assertTrue(dark.isDarkPlate)
        assertEquals(palette.darkAccentArgb, dark.foregroundTintArgb)
        assertNotEquals(light.backgroundStartArgb, dark.backgroundStartArgb)
    }

    @Test
    fun paletteFromSeed_generatesDistinctStartEndAndDarkAccent() {
        val p = TelosIconThemeEngine.paletteFromSeed(0xFF3B82F6.toInt())
        assertNotEquals(p.lightStartArgb, p.lightEndArgb)
        assertNotEquals(p.lightStartArgb, p.darkAccentArgb)
    }
}
