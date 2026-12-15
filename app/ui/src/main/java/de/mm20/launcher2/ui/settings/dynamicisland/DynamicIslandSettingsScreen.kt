package de.mm20.launcher2.ui.settings.dynamicisland
import de.mm20.launcher2.i18n.R as I18nR

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.preferences.GuardedPreference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.islandoverlay.DynamicIslandService
import kotlinx.serialization.Serializable

@Serializable
data object DynamicIslandSettingsRoute : NavKey

@Composable
fun DynamicIslandSettingsScreen() {
    val viewModel: DynamicIslandSettingsScreenVM =
        viewModel(factory = DynamicIslandSettingsScreenVM.Factory)
    val context = LocalContext.current

    val hasOverlayPermission by viewModel.hasOverlayPermission.collectAsStateWithLifecycle(null)
    val hasPhoneStatePermission by viewModel.hasPhoneStatePermission.collectAsStateWithLifecycle(null)
    val enabled by viewModel.enabled.collectAsStateWithLifecycle(false)
    val showCalls by viewModel.showCalls.collectAsStateWithLifecycle(true)
    val showTimer by viewModel.showTimer.collectAsStateWithLifecycle(true)
    val showMedia by viewModel.showMedia.collectAsStateWithLifecycle(true)
    val showCharging by viewModel.showCharging.collectAsStateWithLifecycle(true)
    val showFlashlight by viewModel.showFlashlight.collectAsStateWithLifecycle(true)
    val showAlarm by viewModel.showAlarm.collectAsStateWithLifecycle(true)
    val showSound by viewModel.showSound.collectAsStateWithLifecycle(true)
    val showNotifications by viewModel.showNotifications.collectAsStateWithLifecycle(true)
    val showCalendar by viewModel.showCalendar.collectAsStateWithLifecycle(true)
    val showNetwork by viewModel.showNetwork.collectAsStateWithLifecycle(true)
    val hasNotificationPermission by viewModel.hasNotificationPermission.collectAsStateWithLifecycle(null)
    val hasCalendarPermission by viewModel.hasCalendarPermission.collectAsStateWithLifecycle(null)

    PreferenceScreen(title = stringResource(I18nR.string.preference_screen_dynamic_island)) {
        item {
            PreferenceCategory {
                GuardedPreference(
                    locked = hasOverlayPermission == false,
                    description = stringResource(I18nR.string.missing_permission_dynamic_island),
                    onUnlock = {
                        viewModel.requestOverlayPermission(context as AppCompatActivity)
                    }
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_dynamic_island),
                        summary = stringResource(I18nR.string.preference_dynamic_island_summary),
                        enabled = hasOverlayPermission != false,
                        value = enabled && hasOverlayPermission == true,
                        onValueChanged = {
                            viewModel.setEnabled(it)
                            val serviceIntent = Intent(context, DynamicIslandService::class.java)
                            if (it) {
                                ContextCompat.startForegroundService(context, serviceIntent)
                            } else {
                                context.stopService(serviceIntent)
                            }
                        }
                    )
                }
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.preference_category_dynamic_island_sources)) {
                GuardedPreference(
                    locked = hasPhoneStatePermission == false,
                    description = stringResource(I18nR.string.missing_permission_dynamic_island_calls),
                    onUnlock = {
                        viewModel.requestPhoneStatePermission(context as AppCompatActivity)
                    }
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_dynamic_island_calls),
                        summary = stringResource(I18nR.string.preference_dynamic_island_calls_summary),
                        value = showCalls && hasPhoneStatePermission == true,
                        enabled = hasPhoneStatePermission != false,
                        onValueChanged = { viewModel.setShowCalls(it) },
                    )
                }
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_dynamic_island_timer),
                    summary = stringResource(I18nR.string.preference_dynamic_island_timer_summary),
                    value = showTimer,
                    onValueChanged = viewModel::setShowTimer,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_dynamic_island_media),
                    summary = stringResource(I18nR.string.preference_dynamic_island_media_summary),
                    value = showMedia,
                    onValueChanged = viewModel::setShowMedia,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_dynamic_island_charging),
                    summary = stringResource(I18nR.string.preference_dynamic_island_charging_summary),
                    value = showCharging,
                    onValueChanged = viewModel::setShowCharging,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_dynamic_island_flashlight),
                    summary = stringResource(I18nR.string.preference_dynamic_island_flashlight_summary),
                    value = showFlashlight,
                    onValueChanged = viewModel::setShowFlashlight,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_dynamic_island_alarm),
                    summary = stringResource(I18nR.string.preference_dynamic_island_alarm_summary),
                    value = showAlarm,
                    onValueChanged = viewModel::setShowAlarm,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_dynamic_island_sound),
                    summary = stringResource(I18nR.string.preference_dynamic_island_sound_summary),
                    value = showSound,
                    onValueChanged = viewModel::setShowSound,
                )
                GuardedPreference(
                    locked = hasNotificationPermission == false && !showNotifications,
                    description = stringResource(I18nR.string.missing_permission_dynamic_island_notifications),
                    onUnlock = {
                        viewModel.requestNotificationPermission(context as AppCompatActivity)
                    }
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_dynamic_island_notifications),
                        summary = stringResource(I18nR.string.preference_dynamic_island_notifications_summary),
                        value = showNotifications,
                        onValueChanged = { enabled ->
                            if (enabled && hasNotificationPermission != true) {
                                viewModel.requestNotificationPermission(context as AppCompatActivity)
                            }
                            viewModel.setShowNotifications(enabled)
                        },
                    )
                }
                GuardedPreference(
                    locked = hasCalendarPermission == false && !showCalendar,
                    description = stringResource(I18nR.string.missing_permission_dynamic_island_calendar),
                    onUnlock = {
                        viewModel.requestCalendarPermission(context as AppCompatActivity)
                    }
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_dynamic_island_calendar),
                        summary = stringResource(I18nR.string.preference_dynamic_island_calendar_summary),
                        value = showCalendar,
                        onValueChanged = { enabled ->
                            if (enabled && hasCalendarPermission != true) {
                                viewModel.requestCalendarPermission(context as AppCompatActivity)
                            }
                            viewModel.setShowCalendar(enabled)
                        },
                    )
                }
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_dynamic_island_network),
                    summary = stringResource(I18nR.string.preference_dynamic_island_network_summary),
                    value = showNetwork,
                    onValueChanged = viewModel::setShowNetwork,
                )
            }
        }
    }
}
