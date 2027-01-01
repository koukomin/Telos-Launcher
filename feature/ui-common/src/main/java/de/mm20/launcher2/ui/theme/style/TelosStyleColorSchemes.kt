package de.mm20.launcher2.ui.theme.style

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import de.mm20.launcher2.preferences.ui.theme.TelosDarkVariant
import de.mm20.launcher2.preferences.ui.theme.TelosThemeStyle
import dynamiccolor.ColorSpec
import hct.Hct
import scheme.SchemeTonalSpot

/**
 * Explicit base [ColorScheme] per style + light/dark. Neutrals/surfaces are fixed
 * per style (that is the identity of the style); only the accent family
 * (primary/secondary/tertiary + fixed + inversePrimary + surfaceTint) is replaced
 * by [withAccent] when the accent is dynamic or a non-default static seed.
 *
 * Contrast targets: text roles >= 4.5:1 on their surfaces, icons/large >= 3:1.
 * One accent per screen is a usage rule, enforced by components, not here.
 */
internal fun baseColorScheme(style: TelosThemeStyle, dark: Boolean): ColorScheme =
    when (style) {
        TelosThemeStyle.CalmExpressive -> if (dark) calmDark() else calmLight()
        TelosThemeStyle.MonochromeInstrument -> if (dark) monoDark() else monoLight()
        TelosThemeStyle.LiquidTelos -> if (dark) liquidDark() else liquidLight()
        TelosThemeStyle.LegacyNeon -> if (dark) legacyDark() else legacyLight()
    }

/** OLED transform: true-black surfaces/containers, accents and text unchanged. */
internal fun ColorScheme.withDarkVariant(variant: TelosDarkVariant, dark: Boolean): ColorScheme {
    if (!dark || variant != TelosDarkVariant.Oled) return this
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color(0xFF050505),
        surfaceContainerHigh = Color(0xFF0A0A0A),
        surfaceContainerHighest = Color(0xFF121212),
        surfaceVariant = Color(0xFF1A1A1A),
    )
}

/**
 * Replace the accent family from a seed color, generated with the same
 * material-color-utilities tonal-spot scheme the legacy engine already uses
 * (see ui/theme/colorscheme/ColorScheme.kt, SPEC_2025).
 */
internal fun ColorScheme.withAccentSeed(seed: Color, dark: Boolean, style: TelosThemeStyle): ColorScheme {
    val scheme = SchemeTonalSpot(
        Hct.fromInt(seed.toArgb()),
        dark,
        0.0,
        ColorSpec.SpecVersion.SPEC_2025,
    )
    return withAccentRoles(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        secondary = Color(scheme.secondary),
        onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        style = style,
    )
}

/** Replace the accent family from a system dynamic scheme (API 31+). */
internal fun ColorScheme.withDynamicAccent(dynamic: ColorScheme, style: TelosThemeStyle): ColorScheme =
    withAccentRoles(
        primary = dynamic.primary,
        onPrimary = dynamic.onPrimary,
        primaryContainer = dynamic.primaryContainer,
        onPrimaryContainer = dynamic.onPrimaryContainer,
        secondary = dynamic.secondary,
        onSecondary = dynamic.onSecondary,
        secondaryContainer = dynamic.secondaryContainer,
        onSecondaryContainer = dynamic.onSecondaryContainer,
        tertiary = dynamic.tertiary,
        onTertiary = dynamic.onTertiary,
        tertiaryContainer = dynamic.tertiaryContainer,
        onTertiaryContainer = dynamic.onTertiaryContainer,
        style = style,
    )

private fun ColorScheme.withAccentRoles(
    primary: Color, onPrimary: Color, primaryContainer: Color, onPrimaryContainer: Color,
    secondary: Color, onSecondary: Color, secondaryContainer: Color, onSecondaryContainer: Color,
    tertiary: Color, onTertiary: Color, tertiaryContainer: Color, onTertiaryContainer: Color,
    style: TelosThemeStyle,
): ColorScheme {
    // Monochrome Instrument: a dynamic/seed accent must not colour the UI. Primary and
    // secondary collapse to grayscale; the tertiary signal colour stays as authored.
    val mono = style == TelosThemeStyle.MonochromeInstrument
    fun g(c: Color) = if (mono) c.grayscale() else c
    return copy(
        primary = g(primary), onPrimary = g(onPrimary),
        primaryContainer = g(primaryContainer), onPrimaryContainer = g(onPrimaryContainer),
        secondary = g(secondary), onSecondary = g(onSecondary),
        secondaryContainer = g(secondaryContainer), onSecondaryContainer = g(onSecondaryContainer),
        tertiary = if (mono) this.tertiary else tertiary,
        onTertiary = if (mono) this.onTertiary else onTertiary,
        tertiaryContainer = if (mono) this.tertiaryContainer else tertiaryContainer,
        onTertiaryContainer = if (mono) this.onTertiaryContainer else onTertiaryContainer,
        surfaceTint = g(primary),
        inversePrimary = g(primaryContainer),
        primaryFixed = g(primaryContainer), primaryFixedDim = g(primary),
        onPrimaryFixed = g(onPrimaryContainer), onPrimaryFixedVariant = g(primary),
        secondaryFixed = g(secondaryContainer), secondaryFixedDim = g(secondary),
        onSecondaryFixed = g(onSecondaryContainer), onSecondaryFixedVariant = g(secondary),
        tertiaryFixed = if (mono) this.tertiaryContainer else tertiaryContainer,
        tertiaryFixedDim = if (mono) this.tertiary else tertiary,
        onTertiaryFixed = if (mono) this.onTertiaryContainer else onTertiaryContainer,
        onTertiaryFixedVariant = if (mono) this.tertiary else tertiary,
    )
}

private fun Color.grayscale(): Color {
    val l = luminance()
    return lerp(this, Color(l, l, l), 0.9f)
}

// ---------------------------------------------------------------- Calm Expressive
private fun calmLight() = lightColorScheme(
    primary = Color(0xFF0E5A52), onPrimary = Color.White,
    primaryContainer = Color(0xFFC7E8E0), onPrimaryContainer = Color(0xFF00201B),
    secondary = Color(0xFF4A635E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE8E1), onSecondaryContainer = Color(0xFF06201B),
    tertiary = Color(0xFF5C5470), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE6DEF2), onTertiaryContainer = Color(0xFF1D1830),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF7F8F7), onBackground = Color(0xFF171C1A),
    surface = Color(0xFFF7F8F7), onSurface = Color(0xFF171C1A),
    surfaceVariant = Color(0xFFDEE4E0), onSurfaceVariant = Color(0xFF3F4945),
    outline = Color(0xFF6F7975), outlineVariant = Color(0xFFBEC9C4),
    scrim = Color.Black, inverseSurface = Color(0xFF2B322F),
    inverseOnSurface = Color(0xFFEFF2F0), inversePrimary = Color(0xFF8FD3C6),
    surfaceDim = Color(0xFFD8DDDA), surfaceBright = Color(0xFFF7F8F7),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F4F2),
    surfaceContainer = Color(0xFFEEF1EF), surfaceContainerHigh = Color(0xFFE6EBE8),
    surfaceContainerHighest = Color(0xFFE0E6E2), surfaceTint = Color(0xFF0E5A52),
    primaryFixed = Color(0xFFC7E8E0), primaryFixedDim = Color(0xFFA9D8CC),
    onPrimaryFixed = Color(0xFF00201B), onPrimaryFixedVariant = Color(0xFF0E4A43),
    secondaryFixed = Color(0xFFCCE8E1), secondaryFixedDim = Color(0xFFB1CCC5),
    onSecondaryFixed = Color(0xFF06201B), onSecondaryFixedVariant = Color(0xFF354B46),
    tertiaryFixed = Color(0xFFE6DEF2), tertiaryFixedDim = Color(0xFFCDC2DB),
    onTertiaryFixed = Color(0xFF1D1830), onTertiaryFixedVariant = Color(0xFF4A4258),
)

private fun calmDark() = darkColorScheme(
    primary = Color(0xFF8FD3C6), onPrimary = Color(0xFF00332C),
    primaryContainer = Color(0xFF0E4A43), onPrimaryContainer = Color(0xFFC7E8E0),
    secondary = Color(0xFFB1CCC5), onSecondary = Color(0xFF1E3530),
    secondaryContainer = Color(0xFF354B46), onSecondaryContainer = Color(0xFFCCE8E1),
    tertiary = Color(0xFFCDC2DB), onTertiary = Color(0xFF332B42),
    tertiaryContainer = Color(0xFF4A4258), onTertiaryContainer = Color(0xFFE6DEF2),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF101413), onBackground = Color(0xFFDFE4E1),
    surface = Color(0xFF101413), onSurface = Color(0xFFDFE4E1),
    surfaceVariant = Color(0xFF3F4945), onSurfaceVariant = Color(0xFFBEC9C4),
    outline = Color(0xFF89938F), outlineVariant = Color(0xFF3F4945),
    scrim = Color.Black, inverseSurface = Color(0xFFDFE4E1),
    inverseOnSurface = Color(0xFF2B322F), inversePrimary = Color(0xFF0E5A52),
    surfaceDim = Color(0xFF101413), surfaceBright = Color(0xFF363D3A),
    surfaceContainerLowest = Color(0xFF0B0F0E), surfaceContainerLow = Color(0xFF171C1A),
    surfaceContainer = Color(0xFF1A201E), surfaceContainerHigh = Color(0xFF222927),
    surfaceContainerHighest = Color(0xFF2D3532), surfaceTint = Color(0xFF8FD3C6),
    primaryFixed = Color(0xFFC7E8E0), primaryFixedDim = Color(0xFFA9D8CC),
    onPrimaryFixed = Color(0xFF00201B), onPrimaryFixedVariant = Color(0xFF0E4A43),
    secondaryFixed = Color(0xFFCCE8E1), secondaryFixedDim = Color(0xFFB1CCC5),
    onSecondaryFixed = Color(0xFF06201B), onSecondaryFixedVariant = Color(0xFF354B46),
    tertiaryFixed = Color(0xFFE6DEF2), tertiaryFixedDim = Color(0xFFCDC2DB),
    onTertiaryFixed = Color(0xFF1D1830), onTertiaryFixedVariant = Color(0xFF4A4258),
)

// ---------------------------------------------------------- Monochrome Instrument
private fun monoLight() = lightColorScheme(
    primary = Color(0xFF111111), onPrimary = Color.White,
    primaryContainer = Color(0xFFE2E2E2), onPrimaryContainer = Color(0xFF111111),
    secondary = Color(0xFF5A5A5A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E2E2), onSecondaryContainer = Color(0xFF1B1B1B),
    tertiary = Color(0xFFD94F00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE0D1), onTertiaryContainer = Color(0xFF3D1A00),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    background = Color.White, onBackground = Color(0xFF111111),
    surface = Color.White, onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFE7E7E7), onSurfaceVariant = Color(0xFF444444),
    outline = Color(0xFF767676), outlineVariant = Color(0xFFD0D0D0),
    scrim = Color.Black, inverseSurface = Color(0xFF1B1B1B),
    inverseOnSurface = Color.White, inversePrimary = Color.White,
    surfaceDim = Color(0xFFDEDEDE), surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF0F0F0), surfaceContainerHigh = Color(0xFFE8E8E8),
    surfaceContainerHighest = Color(0xFFE0E0E0), surfaceTint = Color(0xFF111111),
    primaryFixed = Color(0xFFE2E2E2), primaryFixedDim = Color(0xFFC6C6C6),
    onPrimaryFixed = Color(0xFF111111), onPrimaryFixedVariant = Color(0xFF3A3A3A),
    secondaryFixed = Color(0xFFE2E2E2), secondaryFixedDim = Color(0xFFC6C6C6),
    onSecondaryFixed = Color(0xFF1B1B1B), onSecondaryFixedVariant = Color(0xFF444444),
    tertiaryFixed = Color(0xFFFFE0D1), tertiaryFixedDim = Color(0xFFFFB68A),
    onTertiaryFixed = Color(0xFF3D1A00), onTertiaryFixedVariant = Color(0xFF8A3A00),
)

private fun monoDark() = darkColorScheme(
    primary = Color.White, onPrimary = Color(0xFF111111),
    primaryContainer = Color(0xFF2A2A2A), onPrimaryContainer = Color.White,
    secondary = Color(0xFFBDBDBD), onSecondary = Color(0xFF1B1B1B),
    secondaryContainer = Color(0xFF2A2A2A), onSecondaryContainer = Color(0xFFE2E2E2),
    tertiary = Color(0xFFFF7A29), onTertiary = Color(0xFF2A1500),
    tertiaryContainer = Color(0xFF5C2E0E), onTertiaryContainer = Color(0xFFFFE0D1),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF0A0A0A), onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF0A0A0A), onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF2A2A2A), onSurfaceVariant = Color(0xFFBDBDBD),
    outline = Color(0xFF8A8A8A), outlineVariant = Color(0xFF333333),
    scrim = Color.Black, inverseSurface = Color(0xFFF2F2F2),
    inverseOnSurface = Color(0xFF111111), inversePrimary = Color(0xFF111111),
    surfaceDim = Color(0xFF0A0A0A), surfaceBright = Color(0xFF2E2E2E),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF111111),
    surfaceContainer = Color(0xFF171717), surfaceContainerHigh = Color(0xFF1F1F1F),
    surfaceContainerHighest = Color(0xFF282828), surfaceTint = Color.White,
    primaryFixed = Color(0xFFE2E2E2), primaryFixedDim = Color(0xFFC6C6C6),
    onPrimaryFixed = Color(0xFF111111), onPrimaryFixedVariant = Color(0xFF3A3A3A),
    secondaryFixed = Color(0xFFE2E2E2), secondaryFixedDim = Color(0xFFC6C6C6),
    onSecondaryFixed = Color(0xFF1B1B1B), onSecondaryFixedVariant = Color(0xFF444444),
    tertiaryFixed = Color(0xFFFFE0D1), tertiaryFixedDim = Color(0xFFFFB68A),
    onTertiaryFixed = Color(0xFF3D1A00), onTertiaryFixedVariant = Color(0xFF8A3A00),
)

// ------------------------------------------------------------------- Liquid Telos
private fun liquidLight() = lightColorScheme(
    primary = Color(0xFF256B84), onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6F2), onPrimaryContainer = Color(0xFF04222E),
    secondary = Color(0xFF4C626C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2E5EC), onSecondaryContainer = Color(0xFF0B1E25),
    tertiary = Color(0xFF5E5A7D), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE4DFF5), onTertiaryContainer = Color(0xFF1B1830),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF4F8FA), onBackground = Color(0xFF141D21),
    surface = Color(0xFFF4F8FA), onSurface = Color(0xFF141D21),
    surfaceVariant = Color(0xFFDCE5E8), onSurfaceVariant = Color(0xFF3F4A4F),
    outline = Color(0xFF6F7D82), outlineVariant = Color(0xFFBFC9CC),
    scrim = Color.Black, inverseSurface = Color(0xFF293438),
    inverseOnSurface = Color(0xFFEEF3F5), inversePrimary = Color(0xFF9AD1E8),
    surfaceDim = Color(0xFFD6DEE1), surfaceBright = Color(0xFFF4F8FA),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF3F5),
    surfaceContainer = Color(0xFFE9F0F3), surfaceContainerHigh = Color(0xFFE2EAED),
    surfaceContainerHighest = Color(0xFFDAE4E7), surfaceTint = Color(0xFF256B84),
    primaryFixed = Color(0xFFC8E6F2), primaryFixedDim = Color(0xFF9AD1E8),
    onPrimaryFixed = Color(0xFF04222E), onPrimaryFixedVariant = Color(0xFF12495C),
    secondaryFixed = Color(0xFFD2E5EC), secondaryFixedDim = Color(0xFFB6CAD2),
    onSecondaryFixed = Color(0xFF0B1E25), onSecondaryFixedVariant = Color(0xFF354A52),
    tertiaryFixed = Color(0xFFE4DFF5), tertiaryFixedDim = Color(0xFFC8C2E4),
    onTertiaryFixed = Color(0xFF1B1830), onTertiaryFixedVariant = Color(0xFF454168),
)

private fun liquidDark() = darkColorScheme(
    primary = Color(0xFF9AD1E8), onPrimary = Color(0xFF04303F),
    primaryContainer = Color(0xFF12495C), onPrimaryContainer = Color(0xFFC8E6F2),
    secondary = Color(0xFFB6CAD2), onSecondary = Color(0xFF1E3138),
    secondaryContainer = Color(0xFF354A52), onSecondaryContainer = Color(0xFFD2E5EC),
    tertiary = Color(0xFFC8C2E4), onTertiary = Color(0xFF2F2B4A),
    tertiaryContainer = Color(0xFF454168), onTertiaryContainer = Color(0xFFE4DFF5),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF0D1418), onBackground = Color(0xFFDEE6E9),
    surface = Color(0xFF0D1418), onSurface = Color(0xFFDEE6E9),
    surfaceVariant = Color(0xFF3F4A4F), onSurfaceVariant = Color(0xFFBFC9CC),
    outline = Color(0xFF899499), outlineVariant = Color(0xFF3F4A4F),
    scrim = Color.Black, inverseSurface = Color(0xFFDEE6E9),
    inverseOnSurface = Color(0xFF293438), inversePrimary = Color(0xFF256B84),
    surfaceDim = Color(0xFF0D1418), surfaceBright = Color(0xFF333E43),
    surfaceContainerLowest = Color(0xFF080E11), surfaceContainerLow = Color(0xFF141D21),
    surfaceContainer = Color(0xFF16222A), surfaceContainerHigh = Color(0xFF1F2C33),
    surfaceContainerHighest = Color(0xFF2A383F), surfaceTint = Color(0xFF9AD1E8),
    primaryFixed = Color(0xFFC8E6F2), primaryFixedDim = Color(0xFF9AD1E8),
    onPrimaryFixed = Color(0xFF04222E), onPrimaryFixedVariant = Color(0xFF12495C),
    secondaryFixed = Color(0xFFD2E5EC), secondaryFixedDim = Color(0xFFB6CAD2),
    onSecondaryFixed = Color(0xFF0B1E25), onSecondaryFixedVariant = Color(0xFF354A52),
    tertiaryFixed = Color(0xFFE4DFF5), tertiaryFixedDim = Color(0xFFC8C2E4),
    onTertiaryFixed = Color(0xFF1B1830), onTertiaryFixedVariant = Color(0xFF454168),
)

// -------------------------------------------------------------------- Legacy Neon
// Fallback/preview tokens only: when LegacyNeon is selected, LauncherTheme uses the
// existing ThemeRepository scheme, not these. Values mirror the current cyber palette.
private fun legacyLight() = lightColorScheme(
    primary = Color(0xFF007A87), onPrimary = Color.White,
    primaryContainer = Color(0xFFB2F2F7), onPrimaryContainer = Color(0xFF00282E),
    secondary = Color(0xFF007A4D), onSecondary = Color.White,
    secondaryContainer = Color(0xFFB9F5D8), onSecondaryContainer = Color(0xFF00261A),
    tertiary = Color(0xFFC40062), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD9E8), onTertiaryContainer = Color(0xFF38001B),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF2F7F8), onBackground = Color(0xFF10181A),
    surface = Color(0xFFF2F7F8), onSurface = Color(0xFF10181A),
    surfaceVariant = Color(0xFFDCE8EA), onSurfaceVariant = Color(0xFF3F4F52),
    outline = Color(0xFF6F8387), outlineVariant = Color(0xFFBECFD2),
    scrim = Color.Black, inverseSurface = Color(0xFF283236),
    inverseOnSurface = Color(0xFFEDF3F4), inversePrimary = Color(0xFF00F0FF),
    surfaceDim = Color(0xFFD4DEE0), surfaceBright = Color(0xFFF2F7F8),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFECF2F3),
    surfaceContainer = Color(0xFFE6EEF0), surfaceContainerHigh = Color(0xFFDFE9EB),
    surfaceContainerHighest = Color(0xFFD7E3E6), surfaceTint = Color(0xFF007A87),
    primaryFixed = Color(0xFFB2F2F7), primaryFixedDim = Color(0xFF7FE3EC),
    onPrimaryFixed = Color(0xFF00282E), onPrimaryFixedVariant = Color(0xFF00525C),
    secondaryFixed = Color(0xFFB9F5D8), secondaryFixedDim = Color(0xFF7FE8B8),
    onSecondaryFixed = Color(0xFF00261A), onSecondaryFixedVariant = Color(0xFF005C3A),
    tertiaryFixed = Color(0xFFFFD9E8), tertiaryFixedDim = Color(0xFFFFA8CC),
    onTertiaryFixed = Color(0xFF38001B), onTertiaryFixedVariant = Color(0xFF8A0047),
)

private fun legacyDark() = darkColorScheme(
    primary = Color(0xFF00F0FF), onPrimary = Color(0xFF00282E),
    primaryContainer = Color(0xFF00525C), onPrimaryContainer = Color(0xFFB2F2F7),
    secondary = Color(0xFF00E676), onSecondary = Color(0xFF00261A),
    secondaryContainer = Color(0xFF005C3A), onSecondaryContainer = Color(0xFFB9F5D8),
    tertiary = Color(0xFFFF007F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFF8A0047), onTertiaryContainer = Color(0xFFFFD9E8),
    error = Color(0xFFFF1744), onError = Color.White,
    errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF05070D), onBackground = Color(0xFFE3F2F4),
    surface = Color(0xFF05070D), onSurface = Color(0xFFE3F2F4),
    surfaceVariant = Color(0xFF1C2A2E), onSurfaceVariant = Color(0xFFB9CDD1),
    outline = Color(0xFF5F7A80), outlineVariant = Color(0xFF26383C),
    scrim = Color.Black, inverseSurface = Color(0xFFE3F2F4),
    inverseOnSurface = Color(0xFF283236), inversePrimary = Color(0xFF007A87),
    surfaceDim = Color(0xFF05070D), surfaceBright = Color(0xFF22333A),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A1018),
    surfaceContainer = Color(0xFF0D1620), surfaceContainerHigh = Color(0xFF12202C),
    surfaceContainerHighest = Color(0xFF182A38), surfaceTint = Color(0xFF00F0FF),
    primaryFixed = Color(0xFFB2F2F7), primaryFixedDim = Color(0xFF7FE3EC),
    onPrimaryFixed = Color(0xFF00282E), onPrimaryFixedVariant = Color(0xFF00525C),
    secondaryFixed = Color(0xFFB9F5D8), secondaryFixedDim = Color(0xFF7FE8B8),
    onSecondaryFixed = Color(0xFF00261A), onSecondaryFixedVariant = Color(0xFF005C3A),
    tertiaryFixed = Color(0xFFFFD9E8), tertiaryFixedDim = Color(0xFFFFA8CC),
    onTertiaryFixed = Color(0xFF38001B), onTertiaryFixedVariant = Color(0xFF8A0047),
)
