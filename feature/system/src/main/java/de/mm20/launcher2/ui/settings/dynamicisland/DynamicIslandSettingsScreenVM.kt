package de.mm20.launcher2.ui.settings.dynamicisland

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.preferences.ui.DynamicIslandSettings
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

class DynamicIslandSettingsScreenVM(
    private val settings: DynamicIslandSettings,
    private val permissionsManager: PermissionsManager,
) : ViewModel() {

    val enabled = settings.enabled
    fun setEnabled(enabled: Boolean) = settings.setEnabled(enabled)

    val showCalls = settings.showCalls
    fun setShowCalls(showCalls: Boolean) = settings.setShowCalls(showCalls)
    val showTimer = settings.showTimer
    fun setShowTimer(value: Boolean) = settings.setShowTimer(value)
    val showMedia = settings.showMedia
    fun setShowMedia(value: Boolean) = settings.setShowMedia(value)
    val showCharging = settings.showCharging
    fun setShowCharging(value: Boolean) = settings.setShowCharging(value)
    val showFlashlight = settings.showFlashlight
    fun setShowFlashlight(value: Boolean) = settings.setShowFlashlight(value)
    val showAlarm = settings.showAlarm
    fun setShowAlarm(value: Boolean) = settings.setShowAlarm(value)
    val showSound = settings.showSound
    fun setShowSound(value: Boolean) = settings.setShowSound(value)
    val showNotifications = settings.showNotifications
    fun setShowNotifications(value: Boolean) = settings.setShowNotifications(value)
    val showCalendar = settings.showCalendar
    fun setShowCalendar(value: Boolean) = settings.setShowCalendar(value)
    val showNetwork = settings.showNetwork
    fun setShowNetwork(value: Boolean) = settings.setShowNetwork(value)

    val hasNotificationPermission = permissionsManager.hasPermission(PermissionGroup.Notifications)
    fun requestNotificationPermission(context: AppCompatActivity) {
        permissionsManager.requestPermission(context, PermissionGroup.Notifications)
    }
    val hasCalendarPermission = permissionsManager.hasPermission(PermissionGroup.Calendar)
    fun requestCalendarPermission(context: AppCompatActivity) {
        permissionsManager.requestPermission(context, PermissionGroup.Calendar)
    }

    val hasOverlayPermission = permissionsManager.hasPermission(PermissionGroup.OverlayWindow)
    fun requestOverlayPermission(context: AppCompatActivity) {
        permissionsManager.requestPermission(context, PermissionGroup.OverlayWindow)
    }

    val hasPhoneStatePermission = permissionsManager.hasPermission(PermissionGroup.PhoneState)
    fun requestPhoneStatePermission(context: AppCompatActivity) {
        permissionsManager.requestPermission(context, PermissionGroup.PhoneState)
    }

    companion object : KoinComponent {
        val Factory = viewModelFactory {
            initializer {
                DynamicIslandSettingsScreenVM(
                    settings = get(),
                    permissionsManager = get(),
                )
            }
        }
    }
}
