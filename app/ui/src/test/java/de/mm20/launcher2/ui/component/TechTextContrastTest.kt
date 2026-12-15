package de.mm20.launcher2.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TechTextContrastTest {
    @Test fun appChromeUsesThemeForegroundWhenTheAccentIsUnreadable() {
        val background = Color(0xFFF1F8F7)
        val foreground = Color(0xFF145E55)
        assertEquals(foreground, readableTechTextColor(background, TelosCyber.NeonCyan, foreground))
        assertEquals(TelosCyber.NeonCyan, readableTechTextColor(Color.Black, TelosCyber.NeonCyan, foreground))
        assertEquals(Color.Black, readableTechTextColor(background, TelosCyber.NeonCyan, Color.White))
    }

    @Test fun selectedAndUnselectedLabelsContrastAcrossLightAndDarkFills() {
        val backgrounds = listOf(Color.White, Color.Black, Color(0xFF90CAF9), Color(0xFF00E676), Color(0xFF7B1FA2))
        val preferences = listOf(Color.White, Color.Black, Color(0xFF00F0FF), Color(0xFFFF007F))
        for (background in backgrounds) for (preferred in preferences) {
            val actual = readableTechTextColor(background, preferred)
            val high = maxOf(actual.luminance(), background.luminance())
            val low = minOf(actual.luminance(), background.luminance())
            assertTrue("$actual on $background", (high + 0.05f) / (low + 0.05f) >= 4.5f)
        }
    }
}
