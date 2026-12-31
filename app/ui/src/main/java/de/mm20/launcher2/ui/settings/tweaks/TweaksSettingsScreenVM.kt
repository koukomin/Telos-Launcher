package de.mm20.launcher2.ui.settings.tweaks

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.appmanagement.tweaks.DeviceTweak
import de.mm20.launcher2.appmanagement.tweaks.DeviceTweaks
import de.mm20.launcher2.ktx.PrivilegedShell
import de.mm20.launcher2.preferences.tweaks.TweaksSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import de.mm20.launcher2.compat.ShizukuBridge

data class TweaksState(
    val isShizukuAvailable: Boolean = false,
    val isRootAvailable: Boolean = false,
    val supported: Set<DeviceTweak> = emptySet(),
    val enabled: Map<DeviceTweak, Boolean> = emptyMap(),
    val persistOnBoot: Boolean = false,
    val checked: Boolean = false,
    /** Tweaks with a privileged command currently in flight. */
    val pendingTweaks: Set<DeviceTweak> = emptySet(),
    /** Monotonic counter; the UI shows a snackbar whenever it increases. */
    val toggleFailures: Int = 0,
) {
    val hasPrivilegedBackend get() = isShizukuAvailable || isRootAvailable
}

class TweaksSettingsScreenVM(application: Application) : AndroidViewModel(application), KoinComponent {
    private val savedSettings: TweaksSettings by inject()
    private val commands = Mutex()
    private val mutableState = MutableStateFlow(TweaksState())
    val state = mutableState.asStateFlow()

    suspend fun refreshBackendState() = withContext(Dispatchers.IO) {
        commands.withLock {
            val shizuku = runCatching {
                ShizukuBridge.pingBinder() && ShizukuBridge.hasPermission()
            }.getOrDefault(false)
            val root = PrivilegedShell.rootAvailable()
            val snapshot = DeviceTweaks.probe(getApplication<Application>(), shizuku || root)
            val saved = savedSettings.data.first()
            mutableState.update { previous ->
                TweaksState(
                    isShizukuAvailable = shizuku,
                    isRootAvailable = root,
                    supported = snapshot.supported,
                    enabled = snapshot.supported.associateWith { snapshot.values[it] ?: it.saved(saved) },
                    persistOnBoot = saved.persistOnBoot,
                    checked = true,
                    pendingTweaks = previous.pendingTweaks,
                    toggleFailures = previous.toggleFailures,
                )
            }
        }
    }

    fun togglePersistOnBoot(enabled: Boolean) {
        val snapshot = state.value
        if (enabled && (!snapshot.hasPrivilegedBackend || snapshot.supported.isEmpty())) return
        savedSettings.setPersistOnBoot(enabled)
        mutableState.update { it.copy(persistOnBoot = enabled) }
    }

    fun toggle(tweak: DeviceTweak, enabled: Boolean) {
        if (tweak in state.value.pendingTweaks) return
        mutableState.update { it.copy(pendingTweaks = it.pendingTweaks + tweak) }
        viewModelScope.launch {
            try {
            commands.withLock {
                if (!state.value.hasPrivilegedBackend || tweak !in state.value.supported) {
                    mutableState.update { it.copy(toggleFailures = it.toggleFailures + 1) }
                    return@withLock
                }
                val success = withContext(Dispatchers.IO) {
                    // Recheck after a resumed session or a device capability change before mutating settings.
                    val snapshot = DeviceTweaks.probe(getApplication<Application>(), canReadPrivileged = true)
                    tweak in snapshot.supported && DeviceTweaks.set(tweak, enabled)
                }
                if (!success) {
                    mutableState.update { it.copy(toggleFailures = it.toggleFailures + 1) }
                    return@withLock
                }
                when (tweak) {
                    DeviceTweak.ClockSeconds -> savedSettings.setClockSeconds(enabled)
                    DeviceTweak.PeakRefresh120 -> savedSettings.setPeakRefresh120(enabled)
                    DeviceTweak.AlwaysOnDisplay -> savedSettings.setAlwaysOnDisplay(enabled)
                    DeviceTweak.LegacySafeVolume -> savedSettings.setDisableSafeVolume(enabled)
                    DeviceTweak.CallVibration -> savedSettings.setCallVibrateConnect(enabled)
                    DeviceTweak.MobileDataAlwaysOn -> savedSettings.setMobileDataAlwaysOn(enabled)
                }
                mutableState.update { it.copy(enabled = it.enabled + (tweak to enabled)) }
            }
            } finally {
                mutableState.update { it.copy(pendingTweaks = it.pendingTweaks - tweak) }
            }
        }
    }
}
