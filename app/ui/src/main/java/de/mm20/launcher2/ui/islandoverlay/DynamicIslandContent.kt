package de.mm20.launcher2.ui.islandoverlay

import android.app.AlarmManager
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import de.mm20.launcher2.calendar.CalendarRepository
import de.mm20.launcher2.music.MusicService
import de.mm20.launcher2.music.PlaybackState
import de.mm20.launcher2.notifications.NotificationRepository
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.preferences.ui.DynamicIslandSettings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Live overlay slot. Freeze "Island" is Oasis Feng work-profile, not this type. */
sealed class DynamicIslandSlot {
    data object Call : DynamicIslandSlot()
    data class Timer(val remainingMs: Long, val fromLocal: Boolean) : DynamicIslandSlot()
    data class Media(val title: String?, val artist: String?, val playing: Boolean) : DynamicIslandSlot()
    data class Charging(val level: Int) : DynamicIslandSlot()
    data object Flashlight : DynamicIslandSlot()
    data class Alarm(val triggerAt: Long) : DynamicIslandSlot()
    data class Sound(val silent: Boolean) : DynamicIslandSlot()
    data class Notice(val title: String, val count: Int) : DynamicIslandSlot()
    data class Calendar(val title: String, val startTime: Long) : DynamicIslandSlot()
    data object Vpn : DynamicIslandSlot()
}

typealias IslandContent = DynamicIslandSlot

/**
 * Highest score wins; null if nothing live. Sources follow Essentials Island plugins using
 * Telos Phone, Music, Clock alarms, Calendar, Notifications, Flashlight and Network.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DynamicIslandContentProvider(
    private val context: Context,
    private val settings: DynamicIslandSettings,
    private val callStateProvider: CallStateProvider,
    private val timerManager: TimerManager,
    private val musicService: MusicService,
    private val notificationRepository: NotificationRepository,
    private val calendarRepository: CalendarRepository,
    private val permissionsManager: PermissionsManager,
) {
    private val callFlow: Flow<Boolean> = settings.showCalls.flatMapLatest { show ->
        if (show) callStateProvider.isInCall else flowOf(false)
    }

    private val noticeTimerFlow: Flow<Long?> = permissionsManager
        .hasPermission(PermissionGroup.Notifications)
        .flatMapLatest { granted ->
            if (!granted) flowOf(null)
            else notificationRepository.notifications
                .map { notices -> notices.mapNotNull { it.countdownDeadlineMs() }.sorted() }
                .distinctUntilChanged()
                .flatMapLatest { deadlines ->
                    if (deadlines.isEmpty()) flowOf(null)
                    else flow {
                        while (true) {
                            val now = System.currentTimeMillis()
                            val nextDeadline = deadlines.firstOrNull { it > now }
                            if (nextDeadline == null) {
                                emit(null)
                                break
                            }
                            val remaining = nextDeadline - now
                            emit(remaining)
                            delay(minOf(1_000L, remaining))
                        }
                    }
                }
        }

    private val timerFlow: Flow<DynamicIslandSlot.Timer?> = settings.showTimer.flatMapLatest { show ->
        if (!show) flowOf(null)
        else combine(timerManager.state, noticeTimerFlow) { local, fromNotice ->
            val fromLocal = local?.remainingMs?.takeIf { it > 0L }
            when {
                fromLocal != null && (fromNotice == null || fromLocal <= fromNotice) ->
                    DynamicIslandSlot.Timer(fromLocal, fromLocal = true)
                fromNotice != null -> DynamicIslandSlot.Timer(fromNotice, fromLocal = false)
                else -> null
            }
        }
    }

    private val mediaFlow: Flow<DynamicIslandSlot.Media?> = settings.showMedia.flatMapLatest { show ->
        if (!show) flowOf(null)
        else combine(musicService.playbackState, musicService.title, musicService.artist) { state, title, artist ->
            when (state) {
                PlaybackState.Stopped -> null
                PlaybackState.Playing -> DynamicIslandSlot.Media(title, artist, playing = true)
                PlaybackState.Paused ->
                    if (title.isNullOrBlank()) null else DynamicIslandSlot.Media(title, artist, playing = false)
            }
        }
    }

    private val chargingFlow: Flow<DynamicIslandSlot.Charging?> = settings.showCharging.flatMapLatest { show ->
        if (show) batteryCharging(context) else flowOf(null)
    }

    private val flashlightFlow: Flow<Boolean> = settings.showFlashlight.flatMapLatest { show ->
        if (show) torchOn(context) else flowOf(false)
    }

    private val alarmFlow: Flow<DynamicIslandSlot.Alarm?> = settings.showAlarm.flatMapLatest { show ->
        if (show) nextAlarm(context) else flowOf(null)
    }

    private val soundFlow: Flow<DynamicIslandSlot.Sound?> = settings.showSound.flatMapLatest { show ->
        if (show) ringer(context) else flowOf(null)
    }

    private val noticeFlow: Flow<DynamicIslandSlot.Notice?> = settings.showNotifications.flatMapLatest { show ->
        if (!show) flowOf(null)
        else permissionsManager.hasPermission(PermissionGroup.Notifications).flatMapLatest { granted ->
            if (!granted) flowOf(null)
            else {
                val ownPkg = context.packageName
                notificationRepository.notifications.map { list ->
                    val live = list.filter {
                        it.canShowBadge &&
                            it.category != Notification.CATEGORY_TRANSPORT &&
                            !(it.packageName == ownPkg && it.id == DynamicIslandService.NOTIFICATION_ID)
                    }
                    val newest = live.maxByOrNull { it.postTime } ?: return@map null
                    DynamicIslandSlot.Notice(newest.title ?: newest.packageName, live.size)
                }
            }
        }
    }

    private val calendarFlow: Flow<DynamicIslandSlot.Calendar?> = settings.showCalendar.flatMapLatest { show ->
        if (!show) flowOf(null)
        else permissionsManager.hasPermission(PermissionGroup.Calendar).flatMapLatest { granted ->
            if (!granted) flowOf(null)
            else flow {
                while (true) {
                    emit(System.currentTimeMillis())
                    delay(60 * 60 * 1000L)
                }
            }.flatMapLatest { windowStart ->
                combine(
                    calendarRepository.findMany(
                        from = windowStart,
                        to = windowStart + 24 * 60 * 60 * 1000L,
                        excludeAllDayEvents = true,
                    ),
                    flow {
                        while (true) {
                            emit(System.currentTimeMillis())
                            delay(60_000L)
                        }
                    },
                ) { events, now ->
                    val event = events
                        .filter { !it.allDay && (it.startTime ?: 0L) in now..(now + 6 * 60 * 60 * 1000L) }
                        .minByOrNull { it.startTime ?: Long.MAX_VALUE } ?: return@combine null
                    DynamicIslandSlot.Calendar(event.label, event.startTime ?: now)
                }
            }.distinctUntilChanged()
        }
    }

    private val vpnFlow: Flow<Boolean> = settings.showNetwork.flatMapLatest { show ->
        if (show) vpnActive(context) else flowOf(false)
    }

    val content: Flow<IslandContent?> = combine(
        combine(callFlow, timerFlow, mediaFlow, chargingFlow, flashlightFlow) { call, timer, media, charging, torch ->
            listOfNotNull(
                if (call) DynamicIslandSlot.Call to CALL_SCORE else null,
                timer?.let { it to TIMER_SCORE },
                media?.let { it to if (it.playing) MEDIA_SCORE else MEDIA_PAUSED_SCORE },
                charging?.let { it to CHARGING_SCORE },
                if (torch) DynamicIslandSlot.Flashlight to FLASHLIGHT_SCORE else null,
            )
        },
        combine(alarmFlow, soundFlow, noticeFlow, calendarFlow, vpnFlow) { alarm, sound, notice, calendar, vpn ->
            listOfNotNull(
                alarm?.let { it to ALARM_SCORE },
                sound?.let { it to SOUND_SCORE },
                notice?.let { it to NOTICE_SCORE },
                calendar?.let { it to CALENDAR_SCORE },
                if (vpn) DynamicIslandSlot.Vpn to VPN_SCORE else null,
            )
        },
    ) { a, b -> (a + b).maxByOrNull { it.second }?.first }

    companion object {
        private const val CALL_SCORE = 100
        private const val TIMER_SCORE = 80
        private const val NOTICE_SCORE = 70
        private const val FLASHLIGHT_SCORE = 65
        private const val MEDIA_SCORE = 50
        private const val ALARM_SCORE = 45
        private const val CALENDAR_SCORE = 40
        private const val MEDIA_PAUSED_SCORE = 35
        private const val CHARGING_SCORE = 20
        private const val SOUND_SCORE = 15
        private const val VPN_SCORE = 10
    }
}

private fun de.mm20.launcher2.notifications.Notification.countdownDeadlineMs(): Long? {
    if (!isClockTimerSource()) return null
    if (!extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) return null
    val countdown = extras.getBoolean("android.chronometerCountDown", false)
    if (!countdown || whenMs <= 0L) return null
    return whenMs
}

private fun de.mm20.launcher2.notifications.Notification.isClockTimerSource(): Boolean {
    if (category == Notification.CATEGORY_ALARM || category == "stopwatch") return true
    val pkg = packageName.lowercase()
    return pkg.contains("deskclock") || pkg.contains("clock") || pkg.contains("timer")
}

private fun batteryCharging(context: Context): Flow<DynamicIslandSlot.Charging?> {
    val batteryManager = context.getSystemService(BatteryManager::class.java)
        ?: return flowOf(null)
    fun currentInfo(intent: Intent?): DynamicIslandSlot.Charging? {
        val charging = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?.let { it == BatteryManager.BATTERY_STATUS_CHARGING } ?: batteryManager.isCharging
        if (!charging) return null
        return DynamicIslandSlot.Charging(batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
    }
    return islandBroadcastFlow(context, IntentFilter(Intent.ACTION_BATTERY_CHANGED), currentInfo(null), ::currentInfo)
}

private fun torchOn(context: Context): Flow<Boolean> = callbackFlow {
    val cameras = context.getSystemService(CameraManager::class.java)
    trySendBlocking(false)
    if (cameras == null) {
        awaitClose {}
        return@callbackFlow
    }
    val activeTorches = mutableSetOf<String>()
    val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (enabled) activeTorches.add(cameraId) else activeTorches.remove(cameraId)
            trySendBlocking(activeTorches.isNotEmpty())
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (activeTorches.remove(cameraId)) {
                trySendBlocking(activeTorches.isNotEmpty())
            }
        }
    }
    val registered = runCatching { cameras.registerTorchCallback(callback, null) }.isSuccess
    awaitClose { if (registered) runCatching { cameras.unregisterTorchCallback(callback) } }
}.distinctUntilChanged()

private fun nextAlarm(context: Context): Flow<DynamicIslandSlot.Alarm?> = flow {
    val alarms = context.getSystemService(AlarmManager::class.java)
    while (true) {
        val trigger = alarms?.nextAlarmClock?.triggerTime
        val soon = trigger?.takeIf { it - System.currentTimeMillis() in 1..(60 * 60 * 1000L) }
        emit(soon?.let { DynamicIslandSlot.Alarm(it) })
        delay(15_000)
    }
}

private fun ringer(context: Context): Flow<DynamicIslandSlot.Sound?> {
    val audio = context.getSystemService(AudioManager::class.java)
        ?: return flowOf(null)
    fun current(): DynamicIslandSlot.Sound? = when (audio.ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> DynamicIslandSlot.Sound(silent = true)
        AudioManager.RINGER_MODE_VIBRATE -> DynamicIslandSlot.Sound(silent = false)
        else -> null
    }
    return islandBroadcastFlow(context, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION), current()) { current() }
}

private fun vpnActive(context: Context): Flow<Boolean> = callbackFlow {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    if (cm == null) {
        trySendBlocking(false)
        awaitClose {}
        return@callbackFlow
    }
    fun active(): Boolean {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }
    trySendBlocking(active())
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { trySendBlocking(active()) }
        override fun onLost(network: Network) { trySendBlocking(active()) }
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            trySendBlocking(active())
        }
    }
    cm.registerDefaultNetworkCallback(callback)
    awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
}.distinctUntilChanged()
