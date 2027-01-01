package de.mm20.launcher2.ui.theme.style

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.preferences.ui.theme.TelosAccentMode
import de.mm20.launcher2.preferences.ui.theme.TelosThemePrefs
import de.mm20.launcher2.preferences.ui.theme.TelosThemeStyle
import de.mm20.launcher2.ui.theme.motion.scaledBy

/** Where glass (blur/translucency) is allowed for a style. Content layer: never. */
enum class TelosGlassScope { None, FloatingOnly, Chrome }

data class TelosGlassTokens(
    val enabled: Boolean,
    val scope: TelosGlassScope,
    val blurRadius: Dp,
    /** Alpha of the glass container colour over the blurred backdrop. */
    val containerAlpha: Float,
    /** Extra dimming scrim over bright wallpapers, for legibility. */
    val dimmingAlpha: Float,
    /** Hairline border alpha (outlineVariant based). */
    val hairlineAlpha: Float,
)

data class TelosMotionTokens(
    val expressive: Boolean,
    /** Scale applied to pressable surfaces while pressed. */
    val pressedScale: Float,
    /** Shape morph on selection (expressive styles only). */
    val morphOnSelect: Boolean,
)

data class TelosShapeTokens(
    val card: Dp,
    val sheet: Dp,
    val chip: Dp,
    val input: Dp,
    /** 0.dp = hairline-only separation (Monochrome), >0 = tonal/shadow elevation feel. */
    val borderWidth: Dp,
)

/**
 * Fully resolved theme for one (style, dark, prefs) combination. [colorScheme],
 * [typography], [shapes] and [motionScheme] feed MaterialExpressiveTheme in
 * LauncherTheme; the rest is consumed via [LocalTelosTheme] / `MaterialTheme.telos`
 * by shared components (glass nav, cards, chips) as they migrate off neon tokens.
 */
data class TelosThemeTokens(
    val style: TelosThemeStyle,
    val dark: Boolean,
    val colorScheme: ColorScheme,
    val typography: Typography,
    val shapes: Shapes,
    val motionScheme: MotionScheme,
    val motion: TelosMotionTokens,
    val glass: TelosGlassTokens,
    val shapeTokens: TelosShapeTokens,
    /** Semantic colours: signal only, never decoration. */
    val success: Color,
    val warning: Color,
)

/**
 * Pure resolution (no composition): same inputs -> same tokens. [dynamicScheme] is
 * the system dynamic scheme when accent mode is Dynamic and API >= 31, else null
 * and the static seed is used. Unit-testable without Android UI.
 */
fun resolveTelosThemeTokens(
    prefs: TelosThemePrefs,
    dark: Boolean,
    dynamicScheme: ColorScheme? = null,
    reduceAnimations: Boolean = false,
    animationSpeed: Float = 1f,
): TelosThemeTokens {
    val style = prefs.style
    var scheme = baseColorScheme(style, dark)
    scheme = when {
        style == TelosThemeStyle.LegacyNeon -> scheme // legacy path overrides in LauncherTheme
        prefs.accentMode == TelosAccentMode.Dynamic && dynamicScheme != null ->
            scheme.withDynamicAccent(dynamicScheme, style)
        prefs.accentMode == TelosAccentMode.Dynamic ->
            scheme.withAccentSeed(Color(prefs.accentSeedArgb.toInt()), dark, style)
        else -> scheme.withAccentSeed(Color(prefs.accentSeedArgb.toInt()), dark, style)
    }
    scheme = scheme.withDarkVariant(prefs.darkVariant, dark)

    val motion = motionTokensOf(style)
    return TelosThemeTokens(
        style = style,
        dark = dark,
        colorScheme = scheme,
        typography = telosTypographyOf(style),
        shapes = telosShapesOf(style),
        motionScheme = (if (motion.expressive) MotionScheme.expressive() else MotionScheme.standard())
            .scaledBy(!reduceAnimations, animationSpeed),
        motion = motion,
        glass = glassTokensOf(style, prefs.glassEnabled),
        shapeTokens = shapeTokensOf(style),
        success = if (dark) Color(0xFF7BC98F) else Color(0xFF2E7D4F),
        warning = if (dark) Color(0xFFE3B341) else Color(0xFF9A6A00),
    )
}

private fun glassTokensOf(style: TelosThemeStyle, userEnabled: Boolean): TelosGlassTokens =
    when (style) {
        // Glass only on floating nav/toolbar over content, with dimming + hairline.
        TelosThemeStyle.CalmExpressive -> TelosGlassTokens(
            enabled = userEnabled, scope = TelosGlassScope.FloatingOnly,
            blurRadius = 24.dp, containerAlpha = 0.72f, dimmingAlpha = 0.35f, hairlineAlpha = 0.18f,
        )
        // Instrument: no glass, hairlines do the separation.
        TelosThemeStyle.MonochromeInstrument -> TelosGlassTokens(
            enabled = false, scope = TelosGlassScope.None,
            blurRadius = 0.dp, containerAlpha = 1f, dimmingAlpha = 0f, hairlineAlpha = 0.35f,
        )
        // Glass-first chrome (nav, toolbars, sheets' headers), content stays opaque.
        TelosThemeStyle.LiquidTelos -> TelosGlassTokens(
            enabled = userEnabled, scope = TelosGlassScope.Chrome,
            blurRadius = 32.dp, containerAlpha = 0.55f, dimmingAlpha = 0.45f, hairlineAlpha = 0.25f,
        )
        TelosThemeStyle.LegacyNeon -> TelosGlassTokens(
            enabled = userEnabled, scope = TelosGlassScope.Chrome,
            blurRadius = 20.dp, containerAlpha = 0.65f, dimmingAlpha = 0.30f, hairlineAlpha = 0.40f,
        )
    }

private fun motionTokensOf(style: TelosThemeStyle): TelosMotionTokens = when (style) {
    TelosThemeStyle.CalmExpressive ->
        TelosMotionTokens(expressive = true, pressedScale = 0.97f, morphOnSelect = true)
    TelosThemeStyle.MonochromeInstrument ->
        TelosMotionTokens(expressive = false, pressedScale = 0.99f, morphOnSelect = false)
    TelosThemeStyle.LiquidTelos ->
        TelosMotionTokens(expressive = true, pressedScale = 0.96f, morphOnSelect = true)
    TelosThemeStyle.LegacyNeon ->
        TelosMotionTokens(expressive = true, pressedScale = 0.97f, morphOnSelect = false)
}

private fun shapeTokensOf(style: TelosThemeStyle): TelosShapeTokens = when (style) {
    TelosThemeStyle.CalmExpressive ->
        TelosShapeTokens(card = 24.dp, sheet = 28.dp, chip = 12.dp, input = 16.dp, borderWidth = 0.dp)
    TelosThemeStyle.MonochromeInstrument ->
        TelosShapeTokens(card = 8.dp, sheet = 12.dp, chip = 6.dp, input = 8.dp, borderWidth = 1.dp)
    TelosThemeStyle.LiquidTelos ->
        TelosShapeTokens(card = 28.dp, sheet = 32.dp, chip = 16.dp, input = 20.dp, borderWidth = 0.dp)
    TelosThemeStyle.LegacyNeon ->
        TelosShapeTokens(card = 16.dp, sheet = 20.dp, chip = 10.dp, input = 12.dp, borderWidth = 1.dp)
}

internal fun telosShapesOf(style: TelosThemeStyle): Shapes = when (style) {
    TelosThemeStyle.CalmExpressive -> Shapes(
        extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp),
        largeIncreased = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp),
        extraLargeIncreased = RoundedCornerShape(36.dp), extraExtraLarge = RoundedCornerShape(48.dp),
    )
    TelosThemeStyle.MonochromeInstrument -> Shapes(
        extraSmall = RoundedCornerShape(2.dp), small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(6.dp), large = RoundedCornerShape(8.dp),
        largeIncreased = RoundedCornerShape(10.dp), extraLarge = RoundedCornerShape(12.dp),
        extraLargeIncreased = RoundedCornerShape(14.dp), extraExtraLarge = RoundedCornerShape(16.dp),
    )
    TelosThemeStyle.LiquidTelos -> Shapes(
        extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp),
        largeIncreased = RoundedCornerShape(32.dp), extraLarge = RoundedCornerShape(36.dp),
        extraLargeIncreased = RoundedCornerShape(40.dp), extraExtraLarge = RoundedCornerShape(48.dp),
    )
    TelosThemeStyle.LegacyNeon -> Shapes(
        extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp),
        largeIncreased = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(24.dp),
        extraLargeIncreased = RoundedCornerShape(28.dp), extraExtraLarge = RoundedCornerShape(32.dp),
    )
}

/**
 * Typography per style. No letter-spaced ALL-CAPS labels anywhere (Greek tonos
 * problem); hierarchy comes from size/weight. Monochrome uses monospace labels.
 * Font family stays the platform default here; the legacy engine's device-font
 * resolution (typographyOf) still applies on the LegacyNeon path.
 */
internal fun telosTypographyOf(style: TelosThemeStyle): Typography {
    val base = Typography()
    val displayWeight = when (style) {
        TelosThemeStyle.CalmExpressive -> FontWeight.SemiBold
        TelosThemeStyle.MonochromeInstrument -> FontWeight.Bold
        TelosThemeStyle.LiquidTelos -> FontWeight.Medium
        TelosThemeStyle.LegacyNeon -> FontWeight.SemiBold
    }
    val labelFamily = if (style == TelosThemeStyle.MonochromeInstrument) {
        FontFamily.Monospace
    } else {
        FontFamily.Default
    }
    val labelSpacing = if (style == TelosThemeStyle.MonochromeInstrument) 0.06.em else 0.em
    fun TextStyle.sized(size: Int, line: Int, weight: FontWeight) =
        copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)
    return base.copy(
        displayLarge = base.displayLarge.sized(57, 64, displayWeight),
        displayMedium = base.displayMedium.sized(45, 52, displayWeight),
        displaySmall = base.displaySmall.sized(36, 44, displayWeight),
        headlineLarge = base.headlineLarge.sized(32, 40, displayWeight),
        headlineMedium = base.headlineMedium.sized(28, 36, displayWeight),
        headlineSmall = base.headlineSmall.sized(24, 32, displayWeight),
        titleLarge = base.titleLarge.sized(22, 28, FontWeight.SemiBold),
        titleMedium = base.titleMedium.sized(16, 24, FontWeight.SemiBold),
        titleSmall = base.titleSmall.sized(14, 20, FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.sized(16, 24, FontWeight.Normal),
        bodyMedium = base.bodyMedium.sized(14, 20, FontWeight.Normal),
        bodySmall = base.bodySmall.sized(12, 16, FontWeight.Normal),
        labelLarge = base.labelLarge.sized(14, 20, FontWeight.Medium)
            .copy(fontFamily = labelFamily, letterSpacing = labelSpacing),
        labelMedium = base.labelMedium.sized(12, 16, FontWeight.Medium)
            .copy(fontFamily = labelFamily, letterSpacing = labelSpacing),
        labelSmall = base.labelSmall.sized(11, 16, FontWeight.Medium)
            .copy(fontFamily = labelFamily, letterSpacing = labelSpacing),
    )
}

/** Resolved tokens for the current composition; defaults to Calm light outside LauncherTheme. */
val LocalTelosTheme = compositionLocalOf {
    resolveTelosThemeTokens(TelosThemePrefs(), dark = false)
}

val MaterialTheme.telos: TelosThemeTokens
    @Composable get() = LocalTelosTheme.current
