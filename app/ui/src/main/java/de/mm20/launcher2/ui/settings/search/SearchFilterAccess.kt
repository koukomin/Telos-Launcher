package de.mm20.launcher2.ui.settings.search

import de.mm20.launcher2.preferences.protection.CustomPinChangeAuth
import de.mm20.launcher2.preferences.protection.CustomPinState
import de.mm20.launcher2.preferences.protection.changeAuthentication

internal enum class SearchFilterAccess { Pending, Open, Pin, System, Unavailable }

internal fun searchFilterAccess(state: CustomPinState?, hasActivity: Boolean): SearchFilterAccess = when {
    state == null -> SearchFilterAccess.Pending
    !state.settingsLocked -> SearchFilterAccess.Open
    state.changeAuthentication() == CustomPinChangeAuth.ExistingPin -> SearchFilterAccess.Pin
    state.changeAuthentication() == CustomPinChangeAuth.System && hasActivity -> SearchFilterAccess.System
    else -> SearchFilterAccess.Unavailable
}
