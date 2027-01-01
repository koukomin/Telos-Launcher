package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitHealthSharing

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class FitGpsState(
    val track: FitGpsTrack? = null,
    val paused: Boolean = false,
    val saving: Boolean = false,
    val problem: Boolean = false,
)

internal object FitGpsControl {
    const val Start = "start"
    const val Pause = "pause"
    const val Resume = "resume"
    const val Lap = "lap"
    const val Finish = "finish"
    const val Discard = "discard"
    internal val mutable = MutableStateFlow(FitGpsState())
    val state = mutable.asStateFlow()
    fun precise(context: Context) = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    fun command(context: Context, action: String, kind: String? = null): Boolean = runCatching {
        val intent = Intent(context, FitGpsService::class.java).setAction(action).putExtra("kind", kind)
        if (action == Start) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
    }.isSuccess
}

class FitGpsService : Service(), LocationListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val state get() = FitGpsControl.mutable
    private val location by lazy { getSystemService(LocationManager::class.java) }
    private var last: FitGpsPoint? = null
    private var activeStart = 0L
    private var accumulated = 0L
    private var timer: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val current = state.value
        if (current.saving) return START_NOT_STICKY
        when (intent?.action) {
            FitGpsControl.Start -> if (current.track == null) start(intent.getStringExtra("kind"))
            FitGpsControl.Pause -> if (current.track != null && !current.paused) pause()
            FitGpsControl.Resume -> if (current.track != null && current.paused) resume()
            FitGpsControl.Lap -> current.track?.takeIf { !current.paused && it.laps.size < 200 }?.let {
                val seconds = elapsed() / 1000
                if (seconds > (it.laps.lastOrNull()?.atSeconds ?: 0)) state.value =
                    current.copy(track = it.copy(laps = it.laps + FitGpsLap(seconds, it.metres)))
            }
            FitGpsControl.Finish -> if (current.track != null) finish()
            FitGpsControl.Discard -> stop()
            else -> if (current.track == null) stopSelf()
        }
        if (state.value.track == null && intent?.action != FitGpsControl.Start) stopSelf()
        return START_NOT_STICKY
    }

    private fun start(kind: String?) {
        if (kind !in FitGpsMath.kinds || !FitGpsControl.precise(this)) { failStart(); return }
        try {
            val manager = getSystemService(NotificationManager::class.java) ?: error("Notification manager")
            manager.createNotificationChannel(NotificationChannel("fit_gps", getString(I18nR.string.fit_gps_workout), NotificationManager.IMPORTANCE_LOW))
            ServiceCompat.startForeground(this, 1863, notification(paused = false),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            require(location?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true)
            state.value = FitGpsState(FitGpsTrack(kind = requireNotNull(kind), elapsedSeconds = 0, metres = 0.0))
            accumulated = 0L
            resume()
            if (state.value.paused) { failStart(); return }
            timer = scope.launch {
                while (isActive) {
                    delay(1000)
                    val now = state.value
                    val track = now.track ?: break
                    if (!now.paused) {
                        state.value = now.copy(track = track.copy(elapsedSeconds = elapsed() / 1000))
                        if (elapsed() >= 12 * 60 * 60 * 1000L) { pause(); state.value = state.value.copy(problem = true) }
                    }
                }
            }
        } catch (_: Exception) {
            failStart()
        }
    }

    private fun notification(paused: Boolean): android.app.Notification {
        val display = PendingIntent.getActivity(this, 1863,
            SettingsDeepLinkContract.virtualAppIntent(this, SettingsDeepLinkContract.ROUTE_FIT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun action(request: Int, act: String) = PendingIntent.getService(this, request,
            Intent(this, FitGpsService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, "fit_gps")
            .setSmallIcon(BaseR.drawable.ic_glyph_fit).setContentTitle(getString(I18nR.string.fit_gps_workout))
            .setContentText(if (paused) getString(I18nR.string.fit_paused) else null)
            .setContentIntent(display).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setOngoing(true)
            .addAction(0, getString(if (paused) I18nR.string.login_flow_continue else I18nR.string.music_widget_pause),
                action(1865, if (paused) FitGpsControl.Resume else FitGpsControl.Pause))
            .addAction(0, getString(I18nR.string.save), action(1864, FitGpsControl.Finish)).build()
    }
    private fun updateNotification() {
        if (state.value.track == null || state.value.saving) return
        getSystemService(NotificationManager::class.java)?.notify(1863, notification(state.value.paused))
    }

    private fun elapsed() = accumulated + if (activeStart == 0L) 0 else SystemClock.elapsedRealtime() - activeStart
    private fun unsubscribe() { runCatching { location?.removeUpdates(this) } }
    private fun pause() {
        accumulated = elapsed()
        activeStart = 0
        last = null
        unsubscribe()
        state.value = state.value.copy(paused = true, track = state.value.track?.copy(elapsedSeconds = accumulated / 1000))
        updateNotification()
    }

    private fun resume() {
        if (accumulated >= 12 * 60 * 60 * 1000L || (state.value.track?.points?.size ?: 0) >= FitGpsMath.MaxPoints) {
            state.value = state.value.copy(paused = true, problem = true); updateNotification(); return
        }
        last = null
        try {
            val manager = requireNotNull(location)
            require(manager.isProviderEnabled(LocationManager.GPS_PROVIDER))
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2500, 2f, this, Looper.getMainLooper())
            activeStart = SystemClock.elapsedRealtime()
            state.value = state.value.copy(paused = false, problem = false)
            updateNotification()
        } catch (_: Exception) {
            unsubscribe()
            state.value = state.value.copy(paused = true, problem = true)
        }
    }

    override fun onLocationChanged(location: Location) {
        val now = state.value
        val track = now.track?.takeIf { !now.paused && !now.saving } ?: return
        if (track.points.size >= FitGpsMath.MaxPoints) { pause(); state.value = state.value.copy(problem = true); return }
        val timestamp = location.elapsedRealtimeNanos / 1_000_000
        if (timestamp < activeStart || !location.hasAccuracy()) return
        val (point, metres) = FitGpsMath.accept(last, FitGpsPoint(location.latitude, location.longitude, timestamp), location.accuracy) ?: return
        last = point
        state.value = now.copy(track = track.copy(metres = track.metres + metres, points = track.points + point))
    }
    override fun onProviderEnabled(provider: String) = Unit
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit

    override fun onProviderDisabled(provider: String) {
        if (state.value.track != null && !state.value.saving) { pause(); state.value = state.value.copy(problem = true) }
    }

    private fun finish() {
        pause()
        val track = state.value.track ?: return
        state.value = state.value.copy(saving = true, problem = false)
        scope.launch {
            val now = System.currentTimeMillis()
            val type = when (track.kind) {
                "run" -> I18nR.string.fit_exercise_run
                "cycle" -> I18nR.string.fit_exercise_cycle
                else -> I18nR.string.fit_exercise_walk
            }
            val record = LoggedExercise(track.id, getString(type), ((track.elapsedSeconds + 59) / 60).toInt().coerceAtLeast(1),
                0, FitDiary.today(now), track.kind, now)
            try {
                val repo = FitJournalRepository.get(applicationContext)
                repo.saveGps(record, track)
                // An exercise save does not depend on sharing or scheduling having succeeded.
                try { FitHealthSharing.schedulePending(applicationContext, repo) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* Try the durable queue on the next Fit refresh. */ }
                stop()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { state.value = state.value.copy(saving = false, problem = true) }
        }
    }

    private fun failStart() {
        state.value = FitGpsState(problem = true)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    private fun stop() { state.value = FitGpsState(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() {
        unsubscribe()
        timer?.cancel()
        scope.cancel()
        if (state.value.track != null) state.value = FitGpsState(problem = true)
        super.onDestroy()
    }
}
