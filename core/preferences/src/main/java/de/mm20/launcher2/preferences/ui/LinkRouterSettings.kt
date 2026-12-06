package de.mm20.launcher2.preferences.ui

import de.mm20.launcher2.preferences.LauncherDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class LinkRouterSettings internal constructor(
    private val dataStore: LauncherDataStore,
) {
    val enabled
        get() = dataStore.data.map { it.linkRouter.linkRouterEnabled }.distinctUntilChanged()

    fun setEnabled(enabled: Boolean) {
        dataStore.update { it.copy(linkRouter = it.linkRouter.copy(linkRouterEnabled = enabled)) }
    }

    val defaultBrowserPackage
        get() = dataStore.data.map { it.linkRouter.defaultBrowserPackage }.distinctUntilChanged()

    fun setDefaultBrowserPackage(pkg: String?) {
        dataStore.update { it.copy(linkRouter = it.linkRouter.copy(defaultBrowserPackage = pkg)) }
    }

    val knownBrowserPackages
        get() = dataStore.data.map { it.linkRouter.knownBrowserPackages }.distinctUntilChanged()

    fun setKnownBrowserPackages(packages: Set<String>) {
        dataStore.update { it.copy(linkRouter = it.linkRouter.copy(knownBrowserPackages = packages)) }
    }

    val stripTrackingParams
        get() = dataStore.data.map { it.linkRouter.stripTrackingParams }.distinctUntilChanged()

    fun setStripTrackingParams(enabled: Boolean) {
        dataStore.update { it.copy(linkRouter = it.linkRouter.copy(stripTrackingParams = enabled)) }
    }
}
