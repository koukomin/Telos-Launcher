package de.mm20.launcher2.ui.component.scaffold

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import de.mm20.launcher2.ui.component.LocalVirtualTabBackDispatcher
import de.mm20.launcher2.ui.locals.LocalBackStack

/**
 * True inside the body of an active top-level Telos shell ([TelosAppScaffold],
 * [de.mm20.launcher2.ui.component.preferences.PreferenceScreen], or a multi-tab Virtual App hub).
 *
 * When true, any nested child screen automatically suppresses its duplicate outer
 * [de.mm20.launcher2.ui.component.VirtualAppWindow] glass layer, duplicate top app bar,
 * and duplicate Back button.
 */
val LocalTelosChromeOwner = compositionLocalOf { false }

/**
 * True when a Virtual App is mounted as an embedded horizontal page inside the Launcher
 * ([de.mm20.launcher2.ui.launcher.scaffold.components.TelosAppPageComponent]) rather than inside
 * a standalone Activity (`SettingsActivity` / `TelosAppActivity`).
 */
val LocalTelosEmbeddedLauncherPage = compositionLocalOf { false }

/**
 * Pure policy deciding whether the top-left Back navigation button should be shown.
 *
 * - Embedded Launcher pages hide the Back button on their root route (`backStackSize <= 1`) unless
 *   a tab history dispatcher currently has back entries (`hasTabBackHistory`).
 * - Nested sub-routes (`backStackSize > 1`) and standalone Virtual App / Settings activities
 *   show the Back button so users can return to the previous route or close the activity.
 */
fun canShowTelosBackButton(
    backStackSize: Int,
    isEmbeddedLauncherPage: Boolean,
    hasTabBackHistory: Boolean,
): Boolean {
    if (hasTabBackHistory) return true
    if (backStackSize > 1) return true
    return !isEmbeddedLauncherPage
}

@Composable
fun rememberCanShowTelosBackButton(): Boolean {
    val backStack = LocalBackStack.current
    val isEmbedded = LocalTelosEmbeddedLauncherPage.current
    val tabDispatcher = LocalVirtualTabBackDispatcher.current
    val currentRoute = backStack.lastOrNull()
    val hasTabBack = tabDispatcher?.canGoBack(currentRoute) == true
    return canShowTelosBackButton(
        backStackSize = backStack.size,
        isEmbeddedLauncherPage = isEmbedded,
        hasTabBackHistory = hasTabBack,
    )
}

@Composable
fun rememberTelosNavigateBack(): () -> Unit {
    val backStack = LocalBackStack.current
    val isEmbedded = LocalTelosEmbeddedLauncherPage.current
    val tabDispatcher = LocalVirtualTabBackDispatcher.current
    val activity = LocalActivity.current
    return {
        val currentRoute = backStack.lastOrNull()
        if (tabDispatcher?.back(currentRoute) != true) {
            if (backStack.size > 1) {
                backStack.removeLastOrNull()
            } else if (!isEmbedded) {
                (activity as? androidx.activity.ComponentActivity)
                    ?.onBackPressedDispatcher
                    ?.onBackPressed()
                    ?: activity?.finish()
            }
        }
    }
}
