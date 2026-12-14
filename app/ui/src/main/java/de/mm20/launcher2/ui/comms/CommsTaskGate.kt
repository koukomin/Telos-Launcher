package de.mm20.launcher2.ui.comms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.AuthGate
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM

internal fun isCommsTaskRoot(root: Any?): Boolean = root is CommsDashboardRoute

/** Gate every route in a Phone or Messages task, including restored child screens. */
@Composable
internal fun CommsTaskGate(content: @Composable () -> Unit) {
    val backStack = LocalBackStack.current
    if (!isCommsTaskRoot(backStack.firstOrNull())) {
        content()
        return
    }
    val vm: AppLockSettingsScreenVM = viewModel()
    val locked = vm.lockedVirtualApps.collectAsStateWithLifecycle().value ?: return
    val protected = "comms" in locked
    var unlocked by de.mm20.launcher2.ui.component.rememberVirtualAppUnlocked(protected)
    AuthGate(
        enabled = protected,
        title = stringResource(I18nR.string.virtual_app_phone),
        unlocked = unlocked,
        onUnlocked = { unlocked = true },
        onCancelled = { backStack.clear() },
        content = content,
    )
}
