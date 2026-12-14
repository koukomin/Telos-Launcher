package de.mm20.launcher2.ui.component.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.ui.navigation.AppLockSettingsRoute
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.AuthGate

@Composable
fun VirtualAppLockPreference(
    appId: String,
    title: String = stringResource(I18nR.string.preference_password_protection)
) {
    val lockVm: AppLockSettingsScreenVM = viewModel()
    val lockedApps by lockVm.lockedVirtualApps.collectAsState()
    val backStack = LocalBackStack.current
    val isAppLockEnabled by lockVm.enabled.collectAsState()
    VirtualProtectionSwitch(
        identity = appId,
        title = title,
        current = lockedApps?.contains(appId),
        configured = isAppLockEnabled,
        onConfigure = { backStack.add(AppLockSettingsRoute) },
        onSet = { lockVm.setLockedVirtualApp(appId, it) },
    )
}

@Composable
fun VirtualAppTabLockPreference(
    tabId: String,
    title: String = stringResource(I18nR.string.preference_password_protection)
) {
    val lockVm: AppLockSettingsScreenVM = viewModel()
    val lockedTabs by lockVm.lockedVirtualAppTabs.collectAsState()
    val backStack = LocalBackStack.current
    val isAppLockEnabled by lockVm.enabled.collectAsState()
    VirtualProtectionSwitch(
        identity = tabId,
        title = title,
        current = lockedTabs?.contains(tabId),
        configured = isAppLockEnabled,
        onConfigure = { backStack.add(AppLockSettingsRoute) },
        onSet = { lockVm.setLockedVirtualAppTab(tabId, it) },
    )
}

@Composable
private fun VirtualProtectionSwitch(
    identity: String,
    title: String,
    current: Boolean?,
    configured: Boolean?,
    onConfigure: () -> Unit,
    onSet: (Boolean) -> Unit,
) {
    var authenticating by remember(identity) { mutableStateOf(false) }
    val latestCurrent by rememberUpdatedState(current)
    val latestOnSet by rememberUpdatedState(onSet)
    SwitchPreference(
        title = title,
        value = current == true,
        enabled = current != null && configured != null && !authenticating,
        onValueChanged = { requested ->
            when (virtualLockToggleAction(current, requested, configured)) {
                VirtualLockToggleAction.Ignore -> Unit
                VirtualLockToggleAction.Configure -> onConfigure()
                VirtualLockToggleAction.Enable -> onSet(true)
                VirtualLockToggleAction.Authenticate -> authenticating = true
            }
        },
    )
    if (authenticating) {
        AuthGate(
            enabled = true,
            title = title,
            unlocked = false,
            onUnlocked = {
                if (latestCurrent == true) latestOnSet(false)
                authenticating = false
            },
            onCancelled = { authenticating = false },
        ) {}
    }
}
