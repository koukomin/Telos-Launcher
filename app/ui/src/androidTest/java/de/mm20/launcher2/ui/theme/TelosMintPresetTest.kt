package de.mm20.launcher2.ui.theme

import androidx.core.graphics.ColorUtils
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.themes.ThemeBundle
import de.mm20.launcher2.themes.TelosMintAmoledPresetId
import de.mm20.launcher2.themes.colors.StaticColor
import de.mm20.launcher2.themes.isAmoledFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class TelosMintPresetTest {
    @Test fun bundledPresetsDeserializeWithAccessibleColors() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val ids = setOf(
            "telos_mint.kvtheme" to UUID(0L, 178L),
            "telos_mint_amoled.kvtheme" to TelosMintAmoledPresetId,
        )
        for ((file, id) in ids) {
            val bundle = assets.open("theme_presets/$file").bufferedReader().use {
                ThemeBundle.fromJson(it.readText())
            }
            assertNotNull(file, bundle)
            val colors = requireNotNull(bundle?.colors)
            assertEquals(id, colors.id)
            assertEquals(id == TelosMintAmoledPresetId, isAmoledFamily(id))
            for (scheme in listOf(colors.lightColorScheme, colors.darkColorScheme)) {
                fun argb(color: de.mm20.launcher2.themes.colors.Color?) =
                    (color as StaticColor).color
                val pairs = listOf(
                    scheme.onPrimary to scheme.primary,
                    scheme.onPrimaryContainer to scheme.primaryContainer,
                    scheme.onSecondary to scheme.secondary,
                    scheme.onSecondaryContainer to scheme.secondaryContainer,
                    scheme.onTertiary to scheme.tertiary,
                    scheme.onTertiaryContainer to scheme.tertiaryContainer,
                    scheme.onError to scheme.error,
                    scheme.onErrorContainer to scheme.errorContainer,
                    scheme.onSurface to scheme.surface,
                    scheme.onSurfaceVariant to scheme.surfaceContainerHigh,
                    scheme.onBackground to scheme.background,
                    scheme.inverseOnSurface to scheme.inverseSurface,
                )
                pairs.forEach { (foreground, background) ->
                    assertTrue("$file: $foreground on $background",
                        ColorUtils.calculateContrast(argb(foreground), argb(background)) >= 4.5)
                }
            }
            if (id == TelosMintAmoledPresetId) {
                val scheme = colors.darkColorScheme
                listOf(scheme.background, scheme.surface, scheme.surfaceDim, scheme.surfaceBright,
                    scheme.surfaceVariant, scheme.surfaceContainerLowest, scheme.surfaceContainerLow,
                    scheme.surfaceContainer, scheme.surfaceContainerHigh, scheme.surfaceContainerHighest)
                    .forEach { assertEquals(0xff000000.toInt(), (it as StaticColor).color) }
            }
        }
    }
}
