package de.mm20.launcher2.contextprofiles

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.preferences.ChargingType
import de.mm20.launcher2.preferences.ContextProfile
import de.mm20.launcher2.preferences.ContextProfileTrigger
import de.mm20.launcher2.preferences.ui.ContextProfileSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transformLatest
import java.time.ZonedDateTime
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import java.time.LocalTime

/**
 * Resolves which [ContextProfile], if any, should currently be active, given the user's
 * configured profiles and live trigger state (time, WiFi, Bluetooth, Battery Saver).
 *
 * Android broadcasts trigger evaluation while the process has a subscriber. Time windows
 * schedule the next configured boundary in-process, without waking the device.
 */
class ContextProfileManager internal constructor(
    private val context: Context,
    private val settings: ContextProfileSettings,
    private val permissionsManager: PermissionsManager,
) {
    private val connectedBluetoothDeviceNames = MutableStateFlow<Set<String>>(emptySet())

    init {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                @Suppress("DEPRECATION")
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    ?: return
                val name = try {
                    device.name
                } catch (e: SecurityException) {
                    null
                } ?: return
                connectedBluetoothDeviceNames.value = when (intent.action) {
                    BluetoothDevice.ACTION_ACL_CONNECTED -> connectedBluetoothDeviceNames.value + name
                    else -> connectedBluetoothDeviceNames.value - name
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshes = MutableStateFlow(0)

    fun refresh() {
        refreshes.value++
    }

    private val systemChanges = callbackFlow {
        val filter = IntentFilter().apply {
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(Unit)
        awaitClose { context.unregisterReceiver(receiver) }
    }.conflate()

    private val changes = combine(systemChanges, connectedBluetoothDeviceNames, refreshes) { _, _, _ -> Unit }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeProfile: Flow<ContextProfile?> = combine(
        settings.enabled,
        settings.profiles,
        settings.manualOverrideId,
        changes,
    ) { enabled, profiles, manualOverrideId, _ ->
        Triple(enabled, profiles, manualOverrideId)
    }.transformLatest { (enabled, profiles, manualOverrideId) ->
        while (true) {
            emit(resolveActiveProfile(enabled, profiles, manualOverrideId))
            if (!enabled || manualOverrideId != null) break
            val untilBoundary = nextTimeBoundary(profiles, ZonedDateTime.now()) ?: break
            delay(untilBoundary)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)
        .shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

    private fun nextTimeBoundary(profiles: List<ContextProfile>, now: ZonedDateTime): Long? =
        profiles.asSequence().mapNotNull { it.trigger as? ContextProfileTrigger.TimeWindow }
            .flatMap { window ->
                sequenceOf(localTime(window.startHour, window.startMinute), localTime(window.endHour, window.endMinute))
                    .filterNotNull()
            }
            .map { time ->
                val date = now.toLocalDate()
                val today = date.atTime(time).atZone(now.zone)
                val next = if (today.isAfter(now)) today else date.plusDays(1).atTime(time).atZone(now.zone)
                Duration.between(now, next).toMillis().coerceAtLeast(1)
            }
            .minOrNull()

    private fun localTime(hour: Int, minute: Int): LocalTime? =
        if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null

    internal fun resolveActiveProfile(
        enabled: Boolean,
        profiles: List<ContextProfile>,
        manualOverrideId: String?,
    ): ContextProfile? {
        if (!enabled || profiles.isEmpty()) return null
        if (manualOverrideId != null) {
            return profiles.firstOrNull { it.id == manualOverrideId }
        }
        val now = LocalTime.now()
        val ssid = currentWifiSsid()
        val batterySaverOn = isBatterySaverOn()
        val connectedDevices = connectedBluetoothDeviceNames.value
        val chargingType = currentChargingType()
        return profiles.firstOrNull { profile ->
            when (val trigger = profile.trigger) {
                ContextProfileTrigger.Manual -> false
                is ContextProfileTrigger.TimeWindow -> isInWindow(now, trigger)
                is ContextProfileTrigger.Wifi -> ssid != null && ssid in trigger.ssids
                is ContextProfileTrigger.Bluetooth -> connectedDevices.any { it in trigger.deviceNames }
                ContextProfileTrigger.BatterySaver -> batterySaverOn
                is ContextProfileTrigger.Charging -> chargingType != null &&
                        (trigger.type == ChargingType.Any || trigger.type == chargingType)
            }
        }
    }

    private fun isInWindow(now: LocalTime, window: ContextProfileTrigger.TimeWindow): Boolean {
        val start = localTime(window.startHour, window.startMinute) ?: return false
        val end = localTime(window.endHour, window.endMinute) ?: return false
        return start != end && if (start < end) {
            now >= start && now < end
        } else {
            // Window wraps past midnight (e.g. 22:00 - 06:00).
            now >= start || now < end
        }
    }

    private fun currentWifiSsid(): String? {
        if (!permissionsManager.checkPermissionOnce(PermissionGroup.Location)) return null
        return try {
            val wifiManager = context.getSystemService<WifiManager>() ?: return null
            val ssid = wifiManager.connectionInfo?.ssid ?: return null
            ssid.removeSurrounding("\"").takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        } catch (e: SecurityException) {
            null
        }
    }

    private fun isBatterySaverOn(): Boolean {
        val powerManager = context.getSystemService<PowerManager>() ?: return false
        return powerManager.isPowerSaveMode
    }

    /**
     * The kind of charger currently connected, or null if not charging. Android doesn't expose
     * the identity of a specific charger/USB device, only this connection type.
     */
    private fun currentChargingType(): ChargingType? {
        val batteryStatus = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        ) ?: return null
        val plugged = batteryStatus.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        return when (plugged) {
            BatteryManager.BATTERY_PLUGGED_USB -> ChargingType.Usb
            BatteryManager.BATTERY_PLUGGED_AC -> ChargingType.Ac
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> ChargingType.Wireless
            else -> null
        }
    }
}
