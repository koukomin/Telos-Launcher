package de.mm20.launcher2.ui.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelosKeyboardAppearanceTest {
    @Test
    fun appearancePreferenceFallsBackToSystemAndRestoresExplicitTheme() {
        assertEquals(KeyboardTheme.System, KeyboardTheme.fromPreference(null))
        assertEquals(KeyboardTheme.System, KeyboardTheme.fromPreference("retired"))
        KeyboardTheme.entries.forEach { theme ->
            assertEquals(theme, KeyboardTheme.fromPreference(theme.preferenceValue))
        }
    }

    @Test
    fun shortRowsAreCenteredWithoutSqueezingLongerAlphabets() {
        assertEquals(.5f, KeyboardChrome.rowInset(10, 9), 0f)
        assertEquals(0f, KeyboardChrome.rowInset(10, 11), 0f)
        assertEquals(1f, KeyboardChrome.rowInset(10, 5), 0f)
    }

    @Test
    fun staticAccentForegroundsRemainReadableInBothThemes() {
        val accents = listOf(
            Color(0xFF000000),
            Color(0xFFFFFFFF),
            Color(0xFF777777),
            Color(0xFF82B1FF),
            Color(0xFFD500F9),
        )
        for (dark in listOf(false, true)) {
            for (accent in accents) {
                val scheme = accentSeededScheme(dark, accent)
                assertEquals(accent, scheme.primary)
                for (foreground in listOf(scheme.onPrimary, scheme.onSecondary)) {
                    val high = maxOf(accent.luminance(), foreground.luminance())
                    val low = minOf(accent.luminance(), foreground.luminance())
                    assertTrue((high + 0.05f) / (low + 0.05f) >= 4.5f)
                }
            }
        }
    }

    @Test
    fun scaledSizesStayInRange() {
        TelosKeyboardAppearance.keyboardScale = 1.1f
        TelosKeyboardAppearance.keyHeightDp = 52f
        TelosKeyboardAppearance.keyFontSp = 18f
        assertTrue(TelosKeyboardAppearance.scaledKeyHeightDp() <= 84f)
        assertTrue(TelosKeyboardAppearance.scaledFontSp() <= 28f)
        TelosKeyboardAppearance.keyboardScale = 1f
        TelosKeyboardAppearance.keyHeightDp = 52f
        TelosKeyboardAppearance.keyFontSp = 18f
    }
}
