package de.mm20.launcher2.ui.comms

import de.mm20.launcher2.theme.TelosThemeColors
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CommsWidgetThemeTest {
    private val light = TelosThemeColors(false, 1, 2, 3, 4, 5, 6, 7)

    @Test
    fun onlyChangesToWidgetColorsTriggerRefresh() = runBlocking {
        val dark = light.copy(dark = true, surface = 8, onSurface = 9, onSurfaceVariant = 10)
        val palettes = flowOf(
            null, light, light, light.copy(accent = 20), light.copy(outline = 21),
            dark, dark.copy(onAccent = 22), dark.copy(onSurfaceVariant = 11), light,
        ).widgetPalettes().toList()
        assertEquals(
            listOf(
                WidgetThemePalette(3, 4, 5), WidgetThemePalette(8, 9, 10),
                WidgetThemePalette(8, 9, 11), WidgetThemePalette(3, 4, 5),
            ),
            palettes,
        )
    }
}
