package de.mm20.launcher2.ui.component.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.ui.navigation.AppLockSettingsRoute
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.i18n.R as I18nR

@Composable
fun VirtualAppLockPreference(
    appId: String,
    title: String = stringResource(I18nR.string.preference_password_protection)
) {
    val lockVm: AppLockSettingsScreenVM = viewModel()
    val lockedApps by lockVm.lockedVirtualApps.collectAsState()
    val isLocked = lockedApps?.contains(appId) == true
    val backStack = LocalBackStack.current
    val isAppLockEnabled by lockVm.enabled.collectAsState()

    SwitchPreference(
        title = title,
        value = isLocked,
        enabled = lockedApps != null && isAppLockEnabled != null,
        onValueChanged = { on: Boolean ->
            if (on && isAppLockEnabled != true) {
                // Not configured natively, redirect to AppLock settings
                backStack.add(AppLockSettingsRoute)
            } else {
                lockVm.setLockedVirtualApp(appId, on)
            }
        }
    )
}

@Composable
fun VirtualAppTabLockPreference(
    tabId: String,
    title: String = stringResource(I18nR.string.preference_password_protection)
) {
    val lockVm: AppLockSettingsScreenVM = viewModel()
    val lockedTabs by lockVm.lockedVirtualAppTabs.collectAsState()
    val isLocked = lockedTabs?.contains(tabId) == true
    val backStack = LocalBackStack.current
    val isAppLockEnabled by lockVm.enabled.collectAsState()

    SwitchPreference(
        title = title,
        value = isLocked,
        enabled = lockedTabs != null && isAppLockEnabled != null,
        onValueChanged = { on: Boolean ->
            if (on && isAppLockEnabled != true) {
                // Not configured natively, redirect to AppLock settings
                backStack.add(AppLockSettingsRoute)
            } else {
                lockVm.setLockedVirtualAppTab(tabId, on)
            }
        }
    )
}
