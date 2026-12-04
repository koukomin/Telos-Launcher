package de.mm20.launcher2.ui.keyboard

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import de.mm20.launcher2.ui.theme.LauncherTheme

/** The system-facing IME identity and launcher theme stay at the app boundary. */
class TelosKeyboardService : TelosKeyboardInputService() {
    @Composable
    override fun KeyboardTheme(content: @Composable () -> Unit) {
        LauncherTheme(
            wallpaperGlass = false,
            loadingContent = {
                MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                    content()
                }
            },
        ) {
            content()
        }
    }
}
