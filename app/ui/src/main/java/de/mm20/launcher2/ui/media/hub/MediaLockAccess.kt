package de.mm20.launcher2.ui.media.hub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.AuthGate
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM

internal data class MediaUnlocks(val app: Boolean = false, val spaces: Set<String> = emptySet()) {
    fun authorize(space: String) = copy(app = true, spaces = spaces + space)
}

internal fun mediaNeedsUnlock(
    lockedApps: Set<String>,
    lockedTabs: Set<String>,
    space: String,
    unlocks: MediaUnlocks,
): Boolean = ("media" in lockedApps && !unlocks.app) ||
    ("media_$space" in lockedTabs && space !in unlocks.spaces)

/** Older standalone routes must honor the same settings as the Media hub. */
@Composable
fun MediaRouteGuard(space: String, content: @Composable () -> Unit) {
    val backStack = LocalBackStack.current
    val vm: AppLockSettingsScreenVM = viewModel()
    val apps = vm.lockedVirtualApps.collectAsState().value ?: return
    val tabs = vm.lockedVirtualAppTabs.collectAsState().value ?: return
    var unlocks by remember(apps, tabs, space) { mutableStateOf(MediaUnlocks()) }
    key(apps, tabs, space) {
        AuthGate(
            enabled = mediaNeedsUnlock(apps, tabs, space, unlocks),
            title = stringResource(when (space) {
                "video" -> I18nR.string.au9_mediahub_space_video
                "radio" -> I18nR.string.au9_mediahub_space_radio
                else -> I18nR.string.au9_mediahub_space_music
            }),
            unlocked = false,
            onUnlocked = { unlocks = unlocks.authorize(space) },
            onCancelled = { backStack.removeLastOrNull() },
            content = content,
        )
    }
}
