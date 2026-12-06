package de.mm20.launcher2.contextprofiles

import android.app.NotificationManager
import android.content.Context
import android.net.VpnService
import android.util.Log
import de.mm20.launcher2.network.NetworkEngine
import de.mm20.launcher2.network.api.NetworkSettings
import de.mm20.launcher2.network.api.PrivateDnsMode
import de.mm20.launcher2.network.api.PrivateDnsState
import de.mm20.launcher2.network.privatedns.PrivateDnsController
import de.mm20.launcher2.network.privatedns.PrivateDnsResult
import de.mm20.launcher2.preferences.ContextPrivateDnsMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.provider.Settings
import androidx.core.content.getSystemService
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.preferences.ContextProfile
import de.mm20.launcher2.searchable.SavableSearchableRepository
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import java.util.concurrent.atomic.AtomicBoolean

/** Applies device overrides and one-shot actions from the existing active-profile flow. */
class ContextProfileEffectsApplier internal constructor(
    private val context: Context,
    private val contextProfileManager: ContextProfileManager,
    private val permissionsManager: PermissionsManager,
    private val savableSearchableRepository: SavableSearchableRepository,
    private val freezeSweep: ContextProfileFreezeSweep,
    private val network: NetworkEngine,
    private val networkSettings: NetworkSettings,
    private val privateDns: PrivateDnsController,
) {
    private val started = AtomicBoolean(false)

    private var dndForcedByUs = false
    private var savedBrightness: Int? = null
    private var previousActiveProfileId: String? = null

    private val torOverride = ReversibleProfileEffect(
        read = { networkSettings.current.torEnabled },
        write = { enabled ->
            network.setTorEnabled(enabled)
            networkSettings.current.torEnabled == enabled
        },
    )
    private val vpnOverride = ReversibleProfileEffect(
        read = { networkSettings.current.engineWanted },
        write = { enabled ->
            if (enabled && VpnService.prepare(context) != null) false
            else {
                if (enabled) network.start() else network.stop()
                networkSettings.current.engineWanted == enabled
            }
        },
    )
    private val privateDnsOverride = ReversibleProfileEffect(
        read = { (privateDns.observe() as? PrivateDnsResult.Success)?.state },
        write = { state: PrivateDnsState ->
            val hostname = state.hostname
            val result = if (state.mode == PrivateDnsMode.PROVIDER && hostname != null) privateDns.setProvider(hostname)
            else privateDns.setMode(state.mode)
            result is PrivateDnsResult.Success
        },
    )
    private var previousProfile: ContextProfile? = null

    suspend fun start() {
        if (!started.compareAndSet(false, true)) return
        try {
            contextProfileManager.activeProfile.collect { profile ->
                attempt { applyDoNotDisturb(profile?.doNotDisturbOverride) }
                attempt { applyBrightness(profile?.brightnessOverride) }
                withContext(Dispatchers.IO) { applyExternalEffects(profile) }
                attempt { maybeLaunchApp(profile) }
            }
        } finally {
            started.set(false)
        }
    }

    private suspend fun applyExternalEffects(profile: ContextProfile?) {
        val leaving = previousProfile
        previousProfile = profile
        attempt { sweepOnProfileChange(leaving, profile, entering = false, freezeSweep) }

        // Stop an explicitly disabled VPN before changing its Tor configuration. Apply Tor before
        // starting a VPN so that startup builds the right routes from its first packet.
        if (profile?.vpnOverride == false) attempt { vpnOverride.apply(false) }
        attempt { torOverride.apply(profile?.torOverride) }
        if (profile?.vpnOverride != false) attempt { vpnOverride.apply(profile?.vpnOverride) }
        val mode = when (profile?.privateDnsOverride) {
            ContextPrivateDnsMode.Off -> PrivateDnsMode.OFF
            ContextPrivateDnsMode.Automatic -> PrivateDnsMode.AUTOMATIC
            null -> null
        }
        attempt { privateDnsOverride.apply(mode?.let { PrivateDnsState(it) }) }

        attempt { sweepOnProfileChange(leaving, profile, entering = true, freezeSweep) }
    }

    private suspend fun attempt(action: suspend () -> Unit) {
        runCatching { action() }.onFailure { error ->
            if (error is CancellationException) throw error
            Log.w("ContextProfiles", "Could not apply a profile effect", error)
        }
    }

    private fun applyDoNotDisturb(override: Boolean?) {
        if (!permissionsManager.checkPermissionOnce(PermissionGroup.NotificationPolicy)) return
        val notificationManager = context.getSystemService<NotificationManager>() ?: return
        when (override) {
            true -> {
                notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                dndForcedByUs = true
            }

            false -> {
                notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                dndForcedByUs = true
            }

            null -> {
                if (dndForcedByUs) {
                    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                    dndForcedByUs = false
                }
            }
        }
    }

    private fun applyBrightness(overridePercent: Int?) {
        if (!permissionsManager.checkPermissionOnce(PermissionGroup.WriteSettings)) return
        val resolver = context.contentResolver
        if (overridePercent != null) {
            if (savedBrightness == null) {
                savedBrightness = try {
                    Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
                } catch (e: Settings.SettingNotFoundException) {
                    null
                }
            }
            val value = (overridePercent.coerceIn(0, 100) * 255 / 100).coerceIn(1, 255)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, value)
        } else {
            val original = savedBrightness ?: return
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, original)
            savedBrightness = null
        }
    }

    private suspend fun maybeLaunchApp(profile: ContextProfile?) {
        val justActivated = profile?.id != previousActiveProfileId
        previousActiveProfileId = profile?.id
        val key = profile?.launchAppOverride ?: return
        if (!justActivated) return
        val searchable = savableSearchableRepository.getByKeys(listOf(key)).first().firstOrNull()
        searchable?.launch(context, null)
    }
}
