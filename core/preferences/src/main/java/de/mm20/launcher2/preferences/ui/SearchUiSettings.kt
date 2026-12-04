package de.mm20.launcher2.preferences.ui

import de.mm20.launcher2.preferences.LauncherDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class SearchUiSettings internal constructor(
    private val launcherDataStore: LauncherDataStore,
) {
    val launchOnEnter
        get() = launcherDataStore.data.map { it.searchBar.searchLaunchOnEnter }.distinctUntilChanged()

    fun setLaunchOnEnter(launchOnEnter: Boolean) {
        launcherDataStore.update {
            it.copy(searchBar = it.searchBar.copy(searchLaunchOnEnter = launchOnEnter))
        }
    }

    val moveFrozenAppsToEnd
        get() = launcherDataStore.data.map { it.appSearch.moveFrozenAppsToEnd }.distinctUntilChanged()

    fun setMoveFrozenAppsToEnd(move: Boolean) {
        launcherDataStore.update {
            it.copy(appSearch = it.appSearch.copy(moveFrozenAppsToEnd = move))
        }
    }

    val drawerStyle
        get() = launcherDataStore.data.map { it.appSearch.drawerStyle }.distinctUntilChanged()

    fun setDrawerStyle(drawerStyle: de.mm20.launcher2.preferences.DrawerStyle) {
        launcherDataStore.update {
            it.copy(appSearch = it.appSearch.copy(drawerStyle = drawerStyle))
        }
    }

    val hiddenItemsButton
        get() = launcherDataStore.data.map { it.searchResults.hiddenItemsShowButton }.distinctUntilChanged()

    fun setHiddenItemsButton(hiddenItemsButton: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(hiddenItemsShowButton = hiddenItemsButton))
        }
    }

    val radioStationsInSearch
        get() = launcherDataStore.data.map { it.searchResults.radioStationsInSearch }.distinctUntilChanged()

    fun setRadioStationsInSearch(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(radioStationsInSearch = enabled))
        }
    }

    val tvChannelsInSearch
        get() = launcherDataStore.data.map { it.searchResults.tvChannelsInSearch }.distinctUntilChanged()

    fun setTvChannelsInSearch(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(tvChannelsInSearch = enabled))
        }
    }

    val searchAndroidSettings
        get() = launcherDataStore.data.map { it.searchResults.searchAndroidSettings }.distinctUntilChanged()

    fun setSearchAndroidSettings(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(searchAndroidSettings = enabled))
        }
    }

    val searchTelosSettings
        get() = launcherDataStore.data.map { it.searchResults.searchTelosSettings }.distinctUntilChanged()

    fun setSearchTelosSettings(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(searchTelosSettings = enabled))
        }
    }

    val searchTelosAppSettings
        get() = launcherDataStore.data.map { it.searchResults.searchTelosAppSettings }.distinctUntilChanged()

    fun setSearchTelosAppSettings(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(searchTelosAppSettings = enabled))
        }
    }

    val favorites
        get() = launcherDataStore.data.map { it.favorites.favoritesEnabled }.distinctUntilChanged()

    fun setFavorites(favorites: Boolean) {
        launcherDataStore.update {
            it.copy(favorites = it.favorites.copy(favoritesEnabled = favorites))
        }
    }

    val allApps
        get() = launcherDataStore.data.map { it.appSearch.searchAllApps }.distinctUntilChanged()

    fun setAllApps(allAppsGrid: Boolean) {
        launcherDataStore.update {
            it.copy(appSearch = it.appSearch.copy(searchAllApps = allAppsGrid))
        }
    }

    val openKeyboard
        get() = launcherDataStore.data.map { it.searchBar.searchBarKeyboard }.distinctUntilChanged()

    fun setOpenKeyboard(openKeyboard: Boolean) {
        launcherDataStore.update {
            it.copy(searchBar = it.searchBar.copy(searchBarKeyboard = openKeyboard))
        }
    }

    val privateKeyboard
        get() = launcherDataStore.data.map { it.searchBar.privateKeyboard }.distinctUntilChanged()

    fun setPrivateKeyboard(privateKeyboard: Boolean) {
        launcherDataStore.update {
            it.copy(searchBar = it.searchBar.copy(privateKeyboard = privateKeyboard))
        }
    }

    val reversedResults
        get() = launcherDataStore.data.map { it.searchResults.searchResultsReversed }.distinctUntilChanged()

    fun setReversedResults(reversedResults: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(searchResultsReversed = reversedResults))
        }
    }

    val separateWorkProfile
        get() = launcherDataStore.data.map { it.searchResults.separateWorkProfile }.distinctUntilChanged()

    fun setSeparateWorkProfile(separateWorkProfile: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(separateWorkProfile = separateWorkProfile))
        }
    }

    val showAppDetails
        get() = launcherDataStore.data.map { it.appSearch.appsShowDetails }.distinctUntilChanged()

    fun setShowAppDetails(showAppDetails: Boolean) {
        launcherDataStore.update {
            it.copy(appSearch = it.appSearch.copy(appsShowDetails = showAppDetails))
        }
    }

    val commandPalette
        get() = launcherDataStore.data.map { it.searchBar.commandPalette }.distinctUntilChanged()

    fun setCommandPalette(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchBar = it.searchBar.copy(commandPalette = enabled))
        }
    }

    val searchErmisMails
        get() = launcherDataStore.data.map { it.searchResults.searchErmisMails }.distinctUntilChanged()

    fun setSearchErmisMails(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(searchErmisMails = enabled))
        }
    }

    val searchNotes
        get() = launcherDataStore.data.map { it.searchResults.searchNotes }.distinctUntilChanged()

    fun setSearchNotes(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(searchNotes = enabled))
        }
    }

    val searchDocuments
        get() = launcherDataStore.data.map { it.searchResults.searchDocuments }.distinctUntilChanged()

    fun setSearchDocuments(enabled: Boolean) {
        launcherDataStore.update {
            it.copy(searchResults = it.searchResults.copy(searchDocuments = enabled))
        }
    }

}
