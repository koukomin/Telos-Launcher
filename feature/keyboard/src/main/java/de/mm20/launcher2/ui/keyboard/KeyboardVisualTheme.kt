package de.mm20.launcher2.ui.keyboard

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class KeyboardTheme(val preferenceValue: String) {
    System("system"),
    Light("light"),
    Dark("dark"),
    Telos("telos");

    companion object {
        fun fromPreference(value: String?) = entries.firstOrNull { it.preferenceValue == value } ?: System
    }
}

@Composable
fun KeyboardVisualTheme(content: @Composable () -> Unit) {
    val theme = TelosKeyboardAppearance.theme
    if (theme == KeyboardTheme.Telos) {
        // Classic Telos look inherits the launcher theme on purpose.
        content()
        return
    }

    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (theme) {
        KeyboardTheme.Light -> false
        KeyboardTheme.Dark -> true
        else -> systemDark
    }
    val dynamicColor = TelosKeyboardAppearance.dynamicColor
    val accent = TelosKeyboardAppearance.accent
    val colors = remember(context, dark, dynamicColor, accent) {
        if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            accentSeededScheme(dark, accent)
        }
    }
    MaterialTheme(colorScheme = colors, typography = remember { Typography() }, content = content)
}

/**
 * Static scheme used when dynamic colour is off (or below Android 12): the
 * chosen accent swatch becomes the primary colour instead of only tinting
 * the glide trail, with a readable on-primary picked by luminance.
 */
internal fun accentSeededScheme(dark: Boolean, accent: Color): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = if (accent.luminance() > 0.179f) Color.Black else Color.White,
        primaryContainer = accent.copy(alpha = if (dark) 0.35f else 0.22f),
        onPrimaryContainer = base.onSurface,
        secondary = accent,
        onSecondary = if (accent.luminance() > 0.179f) Color.Black else Color.White,
    )
}

object KeyboardChrome {
    private val classic get() = TelosKeyboardAppearance.theme == KeyboardTheme.Telos
    val keyShape get() = RoundedCornerShape(if (classic) 12.dp else 6.dp)
    val actionShape get() = if (classic) keyShape else CircleShape
    val horizontalSpacing get() = if (classic) 3.dp else 4.dp
    val verticalSpacing get() = 6.dp

    /** Each side spacer uses the same sizing unit as one letter key. */
    fun rowInset(referenceKeys: Int, actualKeys: Int): Float =
        ((referenceKeys - actualKeys) / 2f).coerceIn(0f, 1f)
}
