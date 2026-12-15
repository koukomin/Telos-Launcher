package de.mm20.launcher2.appmanagement.battery

import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.telecom.TelecomManager
import de.mm20.launcher2.ktx.PrivilegedShell
import de.mm20.launcher2.preferences.BatteryGroup
import de.mm20.launcher2.preferences.battery.BatterySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Opt-in screen-off power policy. Requires Shizuku or root. Never runs until the user
 * enables it in System → Battery. Incoming calls and user-chosen GPS/comms apps skip
 * the matching disable. The dialer blocklist is not touched.
 */
class BatteryPolicy(
    private val context: Context,
    private val settings: BatterySettings,
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val screenOffEvents = Channel<Boolean>(Channel.CONFLATED)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> screenOffEvents.trySend(true)
                Intent.ACTION_SCREEN_ON -> screenOffEvents.trySend(false)
            }
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        scope.launch {
            collectScreenOffSessions(screenOffEvents.receiveAsFlow(), 20_000L) {
                try {
                    val power = context.getSystemService(android.os.PowerManager::class.java)
                    if (power?.isInteractive == false) runIdleSession()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    android.util.Log.w("BatteryPolicy", "Screen-off power guard failed", failure)
                }
            }
        }
    }

    private suspend fun policy(): BatteryGroup = settings.data.first()

    private suspend fun runIdleSession() {
        val p = policy()
        if (!p.batteryGuardEnabled || !PrivilegedShell.available()) return
        val snap = Snapshot.capture()
        val gpsHold = holdSet(p.batteryGpsHoldPackages, RECOMMENDED_GPS)
        val callHold = holdSet(p.batteryCallHoldPackages, RECOMMENDED_CALL)
        var locationChanged = false
        var dataChanged = false
        var radioChanged = false
        var syncChanged = false
        var micParked = false
        var cameraParked = false
        try {
            if (p.batteryScreenOffGps && snap.locationMode != null && !foregroundIn(gpsHold)) {
                locationChanged = true
                PrivilegedShell.run("settings put secure location_mode 0")
            }
            if (p.batteryScreenOffData && snap.mobileData != null && !foregroundIn(gpsHold + callHold)) {
                dataChanged = true
                PrivilegedShell.run("settings put global mobile_data 0")
            }
            if (p.batteryScreenOffRadio.isNotBlank() && snap.radio != null && !foregroundIn(gpsHold + callHold)) {
                val mode = when (p.batteryScreenOffRadio) {
                    "lte" -> "11"
                    "wcdma" -> "2"
                    "gsm" -> "1"
                    else -> null
                }
                if (mode != null) {
                    radioChanged = true
                    PrivilegedShell.run("settings put global preferred_network_mode $mode")
                }
            }
            if (p.batteryScreenOffMic && !shouldHoldMic(callHold)) {
                withContext(NonCancellable) {
                    micParked = PrivilegedShell.run("cmd sensor_privacy enable microphone")?.exitCode == 0
                }
            }
            if (p.batteryScreenOffCamera && !foregroundIn(callHold)) {
                withContext(NonCancellable) {
                    cameraParked = PrivilegedShell.run("cmd sensor_privacy enable camera")?.exitCode == 0
                }
            }
            if (p.batteryScreenOffSync) {
                syncChanged = true
                runCatching { ContentResolver.setMasterSyncAutomatically(false) }
            }
            runWakeWindows(p)
        } finally {
            withContext(NonCancellable) {
                snap.restoreConnectivity(location = locationChanged, data = dataChanged)
                if (radioChanged) snap.restoreRadio()
                if (syncChanged) snap.restoreSync()
                if (micParked) PrivilegedShell.run("cmd sensor_privacy disable microphone")
                if (cameraParked) PrivilegedShell.run("cmd sensor_privacy disable camera")
            }
        }
    }

    private suspend fun runWakeWindows(p: BatteryGroup): Unit = coroutineScope {
        // Each window restores the state it found before the other window can start.
        val wakeLock = Mutex()
        if (p.batteryWeatherWakeMinutes > 0) launch {
            while (true) {
                delay(p.batteryWeatherWakeMinutes.coerceIn(15, 24 * 60) * 60_000L)
                wakeLock.withLock {
                    val current = policy()
                    if (!current.batteryGuardEnabled || current.batteryWeatherWakeMinutes <= 0) return@launch
                    val beforeWake = Snapshot.capture()
                    try {
                        if (beforeWake.locationMode != null) PrivilegedShell.run("settings put secure location_mode 3")
                        if (beforeWake.mobileData != null) PrivilegedShell.run("settings put global mobile_data 1")
                        delay(45_000)
                    } finally {
                        withContext(NonCancellable) { beforeWake.restoreConnectivity(location = true, data = true) }
                    }
                }
            }
        }
        if (p.batterySyncWakeMinutes > 0) launch {
            while (true) {
                delay(p.batterySyncWakeMinutes.coerceIn(15, 24 * 60) * 60_000L)
                wakeLock.withLock {
                    val current = policy()
                    if (!current.batteryGuardEnabled || current.batterySyncWakeMinutes <= 0) return@launch
                    val beforeWake = Snapshot.capture()
                    try {
                        if (beforeWake.mobileData != null) PrivilegedShell.run("settings put global mobile_data 1")
                        runCatching { ContentResolver.setMasterSyncAutomatically(true) }
                        runCatching { ContentResolver.requestSync(null, null, android.os.Bundle()) }
                        delay(60_000)
                    } finally {
                        withContext(NonCancellable) {
                            beforeWake.restoreConnectivity(location = false, data = true)
                            beforeWake.restoreSync()
                        }
                    }
                }
            }
        }
        // Keep the session alive (and its snapshot owned) even with no wake timers enabled.
        kotlinx.coroutines.awaitCancellation()
    }

    private fun shouldHoldMic(callHold: Set<String>): Boolean {
        val telecom = context.getSystemService(TelecomManager::class.java)
        if (telecom?.isInCall == true) return true
        if (Build.VERSION.SDK_INT >= 31 && telecom?.isInManagedCall == true) return true
        if (foregroundIn(callHold)) return true
        val nm = context.getSystemService(NotificationManager::class.java)
        val active = runCatching { nm?.activeNotifications }.getOrNull().orEmpty()
        return active.any { it.packageName in callHold }
    }

    private fun foregroundIn(packages: Set<String>): Boolean {
        if (packages.isEmpty()) return false
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return false
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 60_000, now) ?: return false
        val top = stats.maxByOrNull { it.lastTimeUsed } ?: return false
        return top.packageName in packages && now - top.lastTimeUsed < 120_000
    }

    private data class Snapshot(
        val locationMode: String?,
        val mobileData: String?,
        val radio: String?,
        val masterSync: Boolean,
    ) {
        suspend fun restoreConnectivity(location: Boolean, data: Boolean) {
            if (location) locationMode?.let { PrivilegedShell.run("settings put secure location_mode $it") }
            if (data) mobileData?.let { PrivilegedShell.run("settings put global mobile_data $it") }
        }

        fun restoreSync() {
            runCatching { ContentResolver.setMasterSyncAutomatically(masterSync) }
        }

        suspend fun restoreRadio() {
            radio?.let { PrivilegedShell.run("settings put global preferred_network_mode $it") }
        }

        companion object {
            private val integerList = Regex("[0-9]+(,[0-9]+)*")

            private suspend fun readSetting(command: String): String? =
                PrivilegedShell.run(command)?.takeIf { it.exitCode == 0 }?.output
                    ?.trim()?.takeIf { integerList.matches(it) }

            suspend fun capture(): Snapshot = Snapshot(
                locationMode = readSetting("settings get secure location_mode"),
                mobileData = readSetting("settings get global mobile_data"),
                radio = readSetting("settings get global preferred_network_mode"),
                masterSync = ContentResolver.getMasterSyncAutomatically(),
            )
        }
    }

    companion object {
        val RECOMMENDED_GPS = listOf(
            "com.google.android.apps.maps",
            "com.waze",
            "app.organicmaps",
            "com.mapswithme.maps.pro",
            "com.here.app.maps",
        )
        val RECOMMENDED_CALL = listOf(
            "com.whatsapp",
            "org.telegram.messenger",
            "org.thunderdog.challegram",
            "org.thoughtcrime.securesms",
            "com.viber.voip",
            "com.google.android.apps.tachyon",
            "us.zoom.videomeetings",
            "com.discord",
            "com.skype.raider",
            "org.jitsi.meet",
            "com.facebook.orca",
        )

        fun holdSet(stored: String, recommended: List<String>): Set<String> {
            val extra = stored.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            return (recommended + extra).toSet()
        }

        fun installedRecommended(context: Context, packages: List<String>): List<String> {
            val pm = context.packageManager
            return packages.filter { pkg ->
                runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
            }
        }
    }
}
