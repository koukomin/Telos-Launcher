package de.mm20.launcher2.ui.theme.style

import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import de.mm20.launcher2.preferences.ui.theme.TelosAccentMode
import de.mm20.launcher2.preferences.ui.theme.TelosThemePrefs
import de.mm20.launcher2.preferences.ui.theme.TelosThemeSettingsProvider
import de.mm20.launcher2.preferences.ui.theme.TelosThemeStyle

/**
 * Collects persisted theme prefs. Initial value is the default prefs (Calm), so the
 * first frame already renders a real theme instead of a loading gate; the stored
 * value replaces it as soon as DataStore emits, and every later write (style,
 * accent, dark variant, glass) recomposes the whole tree immediately — no restart,
 * no Activity recreate. That is the live-switch mechanism for Settings.
 */
@Composable
fun rememberTelosThemePrefs(): TelosThemePrefs {
    val context = LocalContext.current
    val settings = remember(context) { TelosThemeSettingsProvider.get(context) }
    val prefs by remember(settings) { settings.prefs }.collectAsState(TelosThemePrefs())
    return prefs
}

/**
 * Resolves [TelosThemeTokens] for [prefs] + [dark], wiring the system dynamic
 * scheme when the accent mode asks for it (API 31+; static seed below that or
 * when the style is LegacyNeon, whose scheme comes from the legacy engine).
 */
@Composable
fun rememberTelosThemeTokens(
    prefs: TelosThemePrefs,
    dark: Boolean,
    reduceAnimations: Boolean = false,
    animationSpeed: Float = 1f,
): TelosThemeTokens {
    val context = LocalContext.current
    val dynamicScheme = remember(prefs.accentMode, prefs.style, dark, context) {
        if (
            prefs.accentMode == TelosAccentMode.Dynamic &&
            prefs.style != TelosThemeStyle.LegacyNeon &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            null
        }
    }
    return remember(prefs, dark, dynamicScheme, reduceAnimations, animationSpeed) {
        resolveTelosThemeTokens(
            prefs = prefs,
            dark = dark,
            dynamicScheme = dynamicScheme,
            reduceAnimations = reduceAnimations,
            animationSpeed = animationSpeed,
        )
    }
}
