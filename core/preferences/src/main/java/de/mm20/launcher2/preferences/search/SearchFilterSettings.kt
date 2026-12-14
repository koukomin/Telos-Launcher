package de.mm20.launcher2.preferences.search

import de.mm20.launcher2.preferences.KeyboardFilterBarItem
import de.mm20.launcher2.preferences.LauncherDataStore
import de.mm20.launcher2.search.SearchFilters
import kotlinx.coroutines.flow.map

class SearchFilterSettings internal constructor(
    private val launcherDataStore: LauncherDataStore,
) {
    val defaultFilter
        get() = launcherDataStore.data.map { it.searchFilterGroup.searchFilter }

    fun setDefaultFilter(filter: SearchFilters) {
        launcherDataStore.update {
            it.copy(searchFilterGroup = it.searchFilterGroup.copy(searchFilter = filter))
        }
    }

    // INVARIANT: The Reminders switch updates the persisted filter inside the same transaction.
    fun setRemindersEnabled(enabled: Boolean) {
        launcherDataStore.update { current ->
            val filters = current.searchFilterGroup
            current.copy(searchFilterGroup = filters.copy(searchFilter = filters.searchFilter.copy(reminders = enabled)))
        }
    }

    val filterBar
        get() = launcherDataStore.data.map { it.searchFilterGroup.searchFilterBar }

    fun setFilterBar(filterBar: Boolean) {
        launcherDataStore.update {
            it.copy(searchFilterGroup = it.searchFilterGroup.copy(searchFilterBar = filterBar))
        }
    }

    val filterBarItems
        get() = launcherDataStore.data.map { it.searchFilterGroup.searchFilterBarItems.distinct() }

    fun setFilterBarItems(items: List<KeyboardFilterBarItem>) {
        launcherDataStore.update {
            it.copy(searchFilterGroup = it.searchFilterGroup.copy(searchFilterBarItems = items))
        }
    }
}