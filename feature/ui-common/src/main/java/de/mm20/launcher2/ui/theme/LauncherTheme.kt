package de.mm20.launcher2.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import de.mm20.launcher2.preferences.ColorScheme as ColorSchemePref
import de.mm20.launcher2.preferences.ui.BadgeSettings
import de.mm20.launcher2.preferences.ui.PerformanceSettings
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.themes.ThemeRepository
import de.mm20.launcher2.ui.component.LocalBadgeColor
import de.mm20.launcher2.ui.locals.LocalDarkTheme
import de.mm20.launcher2.ui.theme.colorscheme.darkColorSchemeOf
import de.mm20.launcher2.ui.theme.colorscheme.lightColorSchemeOf
import de.mm20.launcher2.ui.theme.motion.scaledBy
import de.mm20.launcher2.ui.theme.shapes.shapesOf
import de.mm20.launcher2.ui.theme.transparency.LocalTransparencyScheme
import de.mm20.launcher2.ui.theme.transparency.transparencySchemeOf
import de.mm20.launcher2.preferences.ui.theme.TelosThemeStyle
import de.mm20.launcher2.ui.theme.style.LocalTelosTheme
import de.mm20.launcher2.ui.theme.style.rememberTelosThemePrefs
import de.mm20.launcher2.ui.theme.style.rememberTelosThemeTokens
import de.mm20.launcher2.ui.theme.typography.typographyOf
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flatMapLatest
import org.koin.compose.koinInject

/** Legacy marker: hosts now declare their surface via [TelosAppTheme] /
 * [TelosAppSurfaceHost]; LauncherTheme no longer wraps content based on it. */
@Deprecated("Use TelosAppTheme(surface = TelosAppSurface.WallpaperGlass) instead")
interface SettingsThemeHost

@Composable
fun LauncherTheme(
    wallpaperGlass: Boolean = true,
    statusBar: TelosStatusBarPolicy = TelosStatusBarPolicy.Auto,
    loadingContent: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val uiSettings: UiSettings = koinInject()
    val themeRepository: ThemeRepository = koinInject()
    val performanceSettings: PerformanceSettings = koinInject()
    val badgeSettings: BadgeSettings = koinInject()
    val frameMonitor = de.mm20.launcher2.ui.performance.rememberDrawerFrameMonitor()
    val reduceDecorativeEffects = frameMonitor?.reduced == true

    val reduceAnimations by remember { performanceSettings.reduceAnimations }.collectAsState(false)
    // Theme engine: style/accent/dark-variant/glass prefs. Collected as a Flow, so a
    // change in Settings recomposes this whole tree immediately (no restart).
    val telosThemePrefs = rememberTelosThemePrefs()
    val telosStyle = telosThemePrefs.style
    val borderEffectPref by remember { uiSettings.cyberTechBorderEffect }.collectAsState("sweep")
    val borderEffect = remember(borderEffectPref, reduceAnimations, reduceDecorativeEffects, telosStyle) {
        // Animated neon borders belong to LegacyNeon only; Monochrome keeps a solid
        // hairline, Calm/Liquid have no tech border.
        when (telosStyle) {
            TelosThemeStyle.LegacyNeon ->
                de.mm20.launcher2.ui.component.TelosTechBorderEffect.fromPref(borderEffectPref)
                    .withReducedMotion(reduceAnimations || reduceDecorativeEffects)
            TelosThemeStyle.MonochromeInstrument ->
                de.mm20.launcher2.ui.component.TelosTechBorderEffect.Solid
            TelosThemeStyle.CalmExpressive, TelosThemeStyle.LiquidTelos ->
                de.mm20.launcher2.ui.component.TelosTechBorderEffect.Off
        }
    }
    val animationSpeed by remember { performanceSettings.animationSpeed }.collectAsState(1f)
    val badgeColorArgb by remember { badgeSettings.notificationColor }.collectAsState(null)
    val badgeColor = badgeColorArgb?.let { Color(it) }

    val themeColors by remember {
        uiSettings.colorsId.flatMapLatest {
            themeRepository.colors.getOrDefault(it)
        }
    }
        .collectAsState(null)

    val themeShapes by remember {
        uiSettings.shapesId.flatMapLatest {
            themeRepository.shapes.getOrDefault(it)
        }
    }
        .collectAsState(null)

    val themeTypography by remember {
        uiSettings.typographyId.flatMapLatest {
            themeRepository.typographies.getOrDefault(it)
        }
    }
        .collectAsState(null)

    val themeTransparencies by remember {
        uiSettings.transparenciesId.flatMapLatest {
            themeRepository.transparencies.getOrDefault(it)
        }
    }
        .collectAsState(null)

    val colorSchemePref by remember {
        uiSettings.colorScheme
    }
        .collectAsState(ColorSchemePref.System)
    val nightStart by remember { uiSettings.colorSchemeNightStart }.collectAsState(20)
    val dayStart by remember { uiSettings.colorSchemeDayStart }.collectAsState(7)
    val fontScale by remember { uiSettings.fontScale }.collectAsState(1f)

    val darkTheme =
        if (
            telosStyle == TelosThemeStyle.LegacyNeon &&
                themeColors != null &&
                de.mm20.launcher2.themes.isAmoledFamily(themeColors!!.id)
        ) {
            true
        } else {
            when (colorSchemePref) {
                ColorSchemePref.Dark -> true
                ColorSchemePref.Light -> false
                ColorSchemePref.System -> isSystemInDarkTheme()
                ColorSchemePref.Time -> rememberIsNight(nightStart, dayStart)
            }
        }

    val legacyStyle = telosStyle == TelosThemeStyle.LegacyNeon
    if (
        legacyStyle && (
            themeColors == null ||
                themeShapes == null ||
                themeTransparencies == null ||
                themeTypography == null
            )
    ) {
        loadingContent()
        return
    }

    // Non-legacy styles resolve entirely from theme-engine tokens and never wait on
    // the ThemeRepository, so switching style is instant even on a cold start.
    val telosTokens = rememberTelosThemeTokens(
        prefs = telosThemePrefs,
        dark = darkTheme,
        reduceAnimations = reduceAnimations,
        animationSpeed = animationSpeed,
    )

    val colorScheme = if (legacyStyle) {
        if (darkTheme) darkColorSchemeOf(themeColors!!) else lightColorSchemeOf(themeColors!!)
    } else {
        telosTokens.colorScheme
    }

    val shapes = if (legacyStyle) shapesOf(themeShapes!!) else telosTokens.shapes
    val typography = if (legacyStyle) typographyOf(themeTypography!!) else telosTokens.typography

    val transparencyScheme = if (legacyStyle) {
        transparencySchemeOf(themeTransparencies!!, darkTheme)
    } else {
        // Glass container alpha doubles as the surface transparency for this style.
        val alpha = if (telosTokens.glass.enabled) telosTokens.glass.containerAlpha else 1f
        de.mm20.launcher2.ui.theme.transparency.TransparencyScheme(
            background = alpha,
            surface = alpha,
            elevatedSurface = alpha,
        )
    }

    val baseDensity = LocalDensity.current
    val view = androidx.compose.ui.platform.LocalView.current
    val window = (view.context as? android.app.Activity)?.window

    if (statusBar == TelosStatusBarPolicy.Auto && !view.isInEditMode && window != null) {
        androidx.compose.runtime.SideEffect {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
            val insetsController = androidx.core.view.WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
    }

    // Publish the resolved scheme for non-Compose hosts (widgets, raw-View
    // overlays, platform dialogs, notification accents) via the sync snapshot.
    val snapshotContext = LocalContext.current
    SideEffect {
        de.mm20.launcher2.theme.TelosThemeSnapshot.write(
            snapshotContext,
            de.mm20.launcher2.theme.TelosThemeColors(
                dark = darkTheme,
                accent = colorScheme.primary.toArgb(),
                onAccent = colorScheme.onPrimary.toArgb(),
                surface = colorScheme.surface.toArgb(),
                onSurface = colorScheme.onSurface.toArgb(),
                onSurfaceVariant = colorScheme.onSurfaceVariant.toArgb(),
                surfaceContainerHigh = colorScheme.surfaceContainerHigh.toArgb(),
                outline = colorScheme.outline.toArgb(),
            ),
        )
    }

    CompositionLocalProvider(
        LocalTelosTheme provides telosTokens,
        LocalDarkTheme provides darkTheme,
        LocalTransparencyScheme provides transparencyScheme,
        LocalBadgeColor provides badgeColor,
        de.mm20.launcher2.ui.component.LocalTelosTechBorderEffect provides borderEffect,
        de.mm20.launcher2.ui.performance.LocalDrawerFrameMonitor provides frameMonitor,
        LocalDensity provides Density(baseDensity.density, baseDensity.fontScale * fontScale),
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            motionScheme =
                if (legacyStyle) {
                    remember(reduceAnimations, animationSpeed) {
                        MotionScheme.expressive().scaledBy(!reduceAnimations, animationSpeed)
                    }
                } else {
                    telosTokens.motionScheme
                },
            content = {
                // Compose's default content colour is black. Without this, icons and texts that sit
                // on a plain background (not in a Surface or Scaffold) are black on the dark theme.
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                    content = {
                        if (wallpaperGlass) {
                            // Backdrop only: the app-surface backing is owned by
                            // TelosAppTheme/TelosAppSurfaceHost, exactly once.
                            de.mm20.launcher2.ui.component.FrostedGlassProvider {
                                content()
                            }
                        } else content()
                    },
                )
            },
        )
    }
}

/**
 * True while the current time falls in the dark ("night") window that starts at [nightStart] and
 * ends at [dayStart] (hours of day, wrapping past midnight). Re-checks every minute so the theme
 * flips at the boundary without restarting the launcher.
 */
@Composable
private fun rememberIsNight(nightStart: Int, dayStart: Int): Boolean {
    var isNight by remember {
        mutableStateOf(computeIsNight(LocalTime.now().hour, nightStart, dayStart))
    }
    LaunchedEffect(nightStart, dayStart) {
        while (true) {
            isNight = computeIsNight(LocalTime.now().hour, nightStart, dayStart)
            delay(60_000L)
        }
    }
    return isNight
}

private fun computeIsNight(hour: Int, nightStart: Int, dayStart: Int): Boolean {
    if (nightStart == dayStart) return false
    val nightLength = ((dayStart - nightStart) + 24) % 24
    val offset = ((hour - nightStart) + 24) % 24
    return offset < nightLength
}
