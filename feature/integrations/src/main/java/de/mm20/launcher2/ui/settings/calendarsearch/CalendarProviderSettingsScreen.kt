package de.mm20.launcher2.ui.settings.calendarsearch
import de.mm20.launcher2.i18n.R as I18nR

import androidx.activity.compose.LocalActivity
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.calendar.providers.CalendarList
import de.mm20.launcher2.plugin.PluginState
import de.mm20.launcher2.plugin.PluginType
import de.mm20.launcher2.themes.colors.atTone
import de.mm20.launcher2.ui.component.preferences.CheckboxPreference
import de.mm20.launcher2.ui.component.preferences.GuardedPreference
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.locals.LocalDarkTheme
import de.mm20.launcher2.ui.settings.plugins.PluginStatusPreference
import de.mm20.launcher2.ui.settings.plugins.PluginSettingsRoute
import de.mm20.launcher2.ui.settings.tasks.TasksIntegrationSettingsRoute

@Composable
fun CalendarProviderSettingsScreen(providerId: String) {
    val viewModel = viewModel<CalendarProviderSettingsScreenVM>()
    LaunchedEffect(providerId) {
        viewModel.init(providerId)
    }

    val enabled by viewModel.isProviderEnabled.collectAsStateWithLifecycle(false)
    val calendarLists by viewModel.calendarLists.collectAsStateWithLifecycle(sortedMapOf<String, List<CalendarList>>())
    val excludedCalendars by viewModel.excludedCalendars.collectAsStateWithLifecycle(emptySet())

    val activity = LocalActivity.current as? AppCompatActivity
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val hasCalendarPermission by viewModel.hasCalendarPermission.collectAsStateWithLifecycle(null)
    val hasTasksPermission by viewModel.hasTasksPermission.collectAsStateWithLifecycle(null)
    val tasksInstalled by viewModel.isTasksAppInstalled.collectAsStateWithLifecycle(null)
    val pluginState by viewModel.pluginState.collectAsStateWithLifecycle(
        null,
        minActiveState = Lifecycle.State.RESUMED,
    )
    val currentPlugin = pluginState?.takeIf {
        it.plugin.authority == providerId && it.plugin.type == PluginType.Calendar
    }
    val providerAvailable = providerId == "local" || providerId == "tasks.org" || currentPlugin != null
    val canEdit = canEditCalendarProvider(
        providerId,
        hasCalendarPermission,
        hasTasksPermission,
        tasksInstalled,
        currentPlugin?.let { it.plugin.enabled && it.state is PluginState.Ready } == true,
    )

    PreferenceScreen(
        title = currentPlugin?.plugin?.label ?: stringResource(I18nR.string.preference_search_calendar)
    ) {
        if (!providerAvailable) {
            return@PreferenceScreen
        }
        item {
            PreferenceCategory {
                val control: @Composable () -> Unit = {
                    SwitchPreference(
                        title =
                            if (providerId == "local") stringResource(I18nR.string.preference_search_calendar)
                            else if (providerId == "tasks.org") stringResource(I18nR.string.preference_search_tasks)
                            else currentPlugin?.plugin?.label.orEmpty(),
                        summary =
                            if (providerId == "local") stringResource(I18nR.string.preference_search_local_calendar_summary)
                            else if (providerId == "tasks.org") stringResource(I18nR.string.preference_search_tasks_summary)
                            else (currentPlugin?.state as? PluginState.Ready)?.text
                                ?: currentPlugin?.plugin?.description,
                        value = enabled,
                        enabled = canEdit,
                        onValueChanged = { if (canEdit) viewModel.setProviderEnabled(providerId, it) },
                    )
                }
                when (providerId) {
                    "local" -> GuardedPreference(
                        locked = hasCalendarPermission == false,
                        onUnlock = activity?.let { { viewModel.requestCalendarPermission(it) } },
                        description = stringResource(I18nR.string.missing_permission_calendar_search_settings),
                        preference = control,
                    )
                    "tasks.org" -> if (tasksInstalled == false) {
                        control()
                        Preference(
                            title = stringResource(I18nR.string.preference_tasks_integration),
                            summary = stringResource(I18nR.string.preference_search_tasks_summary),
                            onClick = { backStack.add(TasksIntegrationSettingsRoute) },
                        )
                    } else {
                        GuardedPreference(
                            locked = hasTasksPermission == false && tasksInstalled == true,
                            onUnlock = activity?.let { { viewModel.requestTasksPermission(it) } },
                            description = stringResource(I18nR.string.missing_permission_tasks_search_settings),
                            preference = control,
                        )
                    }
                    else -> {
                        PluginStatusPreference(currentPlugin?.state, context, control)
                        if (currentPlugin != null && (!currentPlugin.plugin.enabled || currentPlugin.state is PluginState.NoPermission)) {
                            Preference(
                                title = stringResource(I18nR.string.preference_screen_plugins),
                                summary = currentPlugin.plugin.label,
                                onClick = { backStack.add(PluginSettingsRoute(currentPlugin.plugin.packageName)) },
                            )
                        }
                    }
                }
            }
        }
        if (!canEdit) return@PreferenceScreen
        items(calendarLists.toList()) { (k, v) ->
            PreferenceCategory(
                title = k,
            ) {
                for (list in v) {
                    CheckboxPreference(
                        title = list.name,
                        value = !excludedCalendars.contains(list.id),
                        onValueChanged = { if (canEdit) viewModel.setCalendarExcluded(providerId, list.id, !it) },
                        checkboxColors = CheckboxDefaults.colors(
                            checkedColor = if (list.color == 0) MaterialTheme.colorScheme.primary
                            else Color(
                                list.color.atTone(if (LocalDarkTheme.current) 80 else 40)
                            ),
                            checkmarkColor = if (list.color == 0) MaterialTheme.colorScheme.onPrimary
                            else Color(
                                list.color.atTone(if (LocalDarkTheme.current) 20 else 100)
                            )
                        ),
                        enabled = enabled,
                    )
                }
            }
        }
    }
}