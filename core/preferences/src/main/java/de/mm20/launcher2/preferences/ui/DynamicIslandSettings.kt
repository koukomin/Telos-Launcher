package de.mm20.launcher2.preferences.ui

import de.mm20.launcher2.preferences.LauncherDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A small pill overlay, drawn over other apps via SYSTEM_ALERT_WINDOW like the Floating
 * Launcher, showing whichever of active call / running timer / media playback / charging is
 * currently most relevant. Opt-in, off by default.
 */
class DynamicIslandSettings internal constructor(
    private val dataStore: LauncherDataStore,
) {
    val enabled
        get() = dataStore.data.map { it.dynamicIsland.dynamicIslandEnabled }.distinctUntilChanged()

    fun setEnabled(enabled: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandEnabled = enabled)) }
    }

    val showCalls
        get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowCalls }.distinctUntilChanged()

    fun setShowCalls(showCalls: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowCalls = showCalls)) }
    }

    val showTimer get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowTimer }.distinctUntilChanged()
    fun setShowTimer(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowTimer = value)) }
    }

    val showMedia get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowMedia }.distinctUntilChanged()
    fun setShowMedia(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowMedia = value)) }
    }

    val showCharging get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowCharging }.distinctUntilChanged()
    fun setShowCharging(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowCharging = value)) }
    }

    val showFlashlight get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowFlashlight }.distinctUntilChanged()
    fun setShowFlashlight(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowFlashlight = value)) }
    }

    val showAlarm get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowAlarm }.distinctUntilChanged()
    fun setShowAlarm(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowAlarm = value)) }
    }

    val showSound get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowSound }.distinctUntilChanged()
    fun setShowSound(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowSound = value)) }
    }

    val showNotifications get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowNotifications }.distinctUntilChanged()
    fun setShowNotifications(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowNotifications = value)) }
    }

    val showCalendar get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowCalendar }.distinctUntilChanged()
    fun setShowCalendar(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowCalendar = value)) }
    }

    val showNetwork get() = dataStore.data.map { it.dynamicIsland.dynamicIslandShowNetwork }.distinctUntilChanged()
    fun setShowNetwork(value: Boolean) {
        dataStore.update { it.copy(dynamicIsland = it.dynamicIsland.copy(dynamicIslandShowNetwork = value)) }
    }
}
