package de.mm20.launcher2.ui.keyboard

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
