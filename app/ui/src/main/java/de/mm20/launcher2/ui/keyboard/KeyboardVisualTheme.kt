package de.mm20.launcher2.ui.keyboard

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal enum class KeyboardTheme(val preferenceValue: String) {
    System("system"),
    Light("light"),
    Dark("dark"),
    Telos("telos");

    companion object {
        fun fromPreference(value: String?) = entries.firstOrNull { it.preferenceValue == value } ?: System
    }
}

@Composable
internal fun KeyboardVisualTheme(content: @Composable () -> Unit) {
    val theme = TelosKeyboardAppearance.theme
    if (theme == KeyboardTheme.Telos) {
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
    val colors = remember(context, dark) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            if (dark) darkColorScheme() else lightColorScheme()
        }
    }
    MaterialTheme(colorScheme = colors, typography = remember { Typography() }, content = content)
}

internal object KeyboardChrome {
    private val classic get() = TelosKeyboardAppearance.theme == KeyboardTheme.Telos
    val keyShape get() = RoundedCornerShape(if (classic) 12.dp else 6.dp)
    val actionShape get() = if (classic) keyShape else CircleShape
    val horizontalSpacing get() = if (classic) 3.dp else 4.dp
    val verticalSpacing get() = 6.dp

    /** Each side spacer uses the same sizing unit as one letter key. */
    fun rowInset(referenceKeys: Int, actualKeys: Int): Float =
        ((referenceKeys - actualKeys) / 2f).coerceIn(0f, 1f)
}
