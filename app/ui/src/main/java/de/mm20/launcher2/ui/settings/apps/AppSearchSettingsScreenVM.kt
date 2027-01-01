package de.mm20.launcher2.ui.settings.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.preferences.asPreferenceState
import de.mm20.launcher2.preferences.ui.SearchUiSettings
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class AppSearchSettingsScreenVM : ViewModel(), KoinComponent {
    private val searchUiSettings: SearchUiSettings by inject()

    val allApps = searchUiSettings.allApps.asPreferenceState(viewModelScope, null)
    val showAppDetails = searchUiSettings.showAppDetails.asPreferenceState(viewModelScope, null)
    val moveFrozenAppsToEnd = searchUiSettings.moveFrozenAppsToEnd.asPreferenceState(viewModelScope, null)
    val drawerStyle = searchUiSettings.drawerStyle.asPreferenceState(viewModelScope, de.mm20.launcher2.preferences.DrawerStyle.Classic)

    fun setAllApps(allApps: Boolean) = searchUiSettings.setAllApps(allApps)
    fun setHideAppDetails(hideAppDetails: Boolean) = searchUiSettings.setShowAppDetails(hideAppDetails)
    fun setMoveFrozenAppsToEnd(move: Boolean) = searchUiSettings.setMoveFrozenAppsToEnd(move)
    fun setDrawerStyle(style: de.mm20.launcher2.preferences.DrawerStyle) = searchUiSettings.setDrawerStyle(style)
}
