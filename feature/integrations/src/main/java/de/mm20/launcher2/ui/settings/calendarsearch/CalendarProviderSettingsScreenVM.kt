package de.mm20.launcher2.ui.settings.calendarsearch

import android.os.Process
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import de.mm20.launcher2.applications.AppRepository
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.calendar.CalendarRepository
import de.mm20.launcher2.plugins.PluginService
import de.mm20.launcher2.preferences.search.CalendarSearchSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class CalendarProviderSettingsScreenVM: ViewModel(), KoinComponent {
    private val providerId = MutableStateFlow<String>("")

    fun init(providerId: String) {
        this.providerId.value = providerId
    }

    private val calendarSearchSettings: CalendarSearchSettings by inject()
    private val calendarRepository: CalendarRepository by inject()
    private val pluginService: PluginService by inject()
    private val permissionsManager: PermissionsManager by inject()
    private val appRepository: AppRepository by inject()

    val hasCalendarPermission = permissionsManager.hasPermission(PermissionGroup.Calendar)
    val hasTasksPermission = permissionsManager.hasPermission(PermissionGroup.Tasks)
    val isTasksAppInstalled = appRepository.findOne("org.tasks", Process.myUserHandle()).map { it != null }

    fun requestCalendarPermission(activity: AppCompatActivity) {
        permissionsManager.requestPermission(activity, PermissionGroup.Calendar)
    }

    fun requestTasksPermission(activity: AppCompatActivity) {
        permissionsManager.requestPermission(activity, PermissionGroup.Tasks)
    }

    private fun canWriteCurrentNativeProvider(id: String): Boolean =
        when (id) {
            "local" -> permissionsManager.checkPermissionOnce(PermissionGroup.Calendar)
            "tasks.org" -> permissionsManager.checkPermissionOnce(PermissionGroup.Tasks)
            else -> id.isNotBlank() // Plugin readiness is checked by the current provider UI.
        }

    val pluginState = providerId.flatMapLatest { pluginService.getPluginWithState(it) }

    val isProviderEnabled = providerId.flatMapLatest { calendarSearchSettings.isProviderEnabled(it) }
    fun setProviderEnabled(providerId: String, enabled: Boolean) {
        if (providerId != this.providerId.value || !canWriteCurrentNativeProvider(providerId)) return
        calendarSearchSettings.setProviderEnabled(providerId, enabled)
    }

    val calendarLists = providerId
        .flatMapLatest { calendarRepository.getCalendars(it) }
        .map { it.groupBy { it.owner }.toSortedMap(compareBy { it }) }

    val excludedCalendars = calendarSearchSettings.excludedCalendars

    fun setCalendarExcluded(providerId: String, calendarId: String, excluded: Boolean) {
        if (providerId != this.providerId.value || !canWriteCurrentNativeProvider(providerId)) return
        calendarSearchSettings.setCalendarExcluded(calendarId, excluded)
    }
}