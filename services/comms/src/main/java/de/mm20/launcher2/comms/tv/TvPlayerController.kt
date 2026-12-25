package de.mm20.launcher2.comms.tv
import de.mm20.launcher2.i18n.R as I18nR

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import de.mm20.launcher2.base.containedScope
import de.mm20.launcher2.comms.media.PlaybackCoordinator
import de.mm20.launcher2.comms.media.ReconnectPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Plays live TV in the app process with Media3 (HLS, DASH and progressive streams) and heals itself:
 *
 * 1. a stream that fails, or is not ready within [TvFailover.READY_TIMEOUT_MS], is replaced by the next
 *    stream of the same channel (the preferred stream first, streams that failed in the last 24 hours last);
 * 2. when all streams failed, the catalog's streams file is checked once (conditional GET); if the
 *    catalog changed, streams that were not tried yet are used;
 * 3. only then [error] is set.
 *
 * When a channel starts and the cached catalog is older than 24 hours a quiet refresh runs in the
 * background without delaying playback. Failed streams are remembered for 24 hours in [TvSettings].
 *
 * Playing TV pauses music and radio like a video does ([PlaybackCoordinator]); when something else
 * takes the audio focus, TV pauses and the coordinator forgets TV. Audio focus and noisy-audio pausing
 * are handled by ExoPlayer. The ExoPlayer exists only between [play] and [stop], so nothing holds a wake
 * lock or a decoder while TV is closed.
 *
 * Leaving the app with the screen on pauses TV if [TvSettings.keepPlayingInBackground] is off.
 * Locking or turning off the screen keeps current audio playing regardless of the setting. These
 * transitions never start a paused channel. [TvPlaybackService] provides the playback controls.
 *
 * All functions must be called on the main thread; the flows can be collected anywhere.
 */
class TvPlayerController(
    context: Context,
    private val catalog: TvCatalog,
    private val repository: TvRepository,
    private val settings: TvSettings,
) {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val scope = containedScope(Dispatchers.Main.immediate)

    private val httpFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(8_000)
        .setUserAgent(DEFAULT_USER_AGENT)

    private var exo: ExoPlayer? = null

    private val _player = MutableStateFlow<Player?>(null)
    private val _channel = MutableStateFlow<TvChannel?>(null)
    private val _playing = MutableStateFlow(false)
    private val _buffering = MutableStateFlow(false)
    private val _error = MutableStateFlow<TvPlayerError?>(null)
    private val _streamIndex = MutableStateFlow(-1)
    private val _recovering = MutableStateFlow(false)

    /** The ExoPlayer to attach to a PlayerView; null while nothing is open */
    val player: StateFlow<Player?> get() = _player
    /** The channel being played (also while it is buffering or failing over); null after [stop] */
    val currentChannel: StateFlow<TvChannel?> get() = _channel
    /** True while the picture is actually playing */
    val isPlaying: StateFlow<Boolean> get() = _playing
    /** True while loading or rebuffering, including the time a failover takes */
    val isBuffering: StateFlow<Boolean> get() = _buffering
    /** Set only after all streams and the catalog check failed; cleared by the next [play] */
    val error: StateFlow<TvPlayerError?> get() = _error
    /** Index into [TvChannel.streams] of the stream being tried or played, -1 if none */
    val streamIndex: StateFlow<Int> get() = _streamIndex
    /** True while the controller looks for another stream or asks the catalog for updates (UI: "looking for another stream") */
    val isRecovering: StateFlow<Boolean> get() = _recovering
    /** Status of the catalog download, for a Refresh button and a "last updated" text */
    val refreshStatus: StateFlow<TvRefreshStatus> get() = catalog.refreshStatus
    /** True while the connection is lost and the controller tries to get the same stream back (no error, no failover) */
    val reconnecting: StateFlow<Boolean> get() = _reconnecting
    /** True while [reconnecting] and the device is offline (UI: "Waiting for the connection…") */
    val waitingForNetwork: StateFlow<Boolean> get() = _waiting

    private val _reconnecting = MutableStateFlow(false)
    private val _waiting = MutableStateFlow(false)
    private val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val reconnectPolicy = ReconnectPolicy()
    private var currentStream: TvStream? = null
    private var droppedWhileOffline = false
    private var netCallbackRegistered = false

    private val retryRunnable = Runnable { retryCurrent() }

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { handler.post { onNetworkChanged() } }
        override fun onLost(network: Network) { handler.post { onNetworkChanged() } }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { handler.post { onNetworkChanged() } }
    }

    private var queue: List<TvChannel> = emptyList()
    private var generation = 0
    private var ordered: List<TvStream> = emptyList()
    private var preferredUrl: String? = null
    private val tried = HashSet<String>()
    private var catalogChecked = false
    private var currentUrl = ""
    private var everReady = false
    private var wantsPlayback = false
    private var liveWindowRetried = false
    private var coordinatorOwner: Long? = null

    private val timeout = Runnable { onStreamFailed() }

    // ---- leaving the app / screen off ----
    private var inBackground = false
    private val hostActivities = HashSet<Activity>()
    private var callbacksRegistered = false
    private var screenReceiver: BroadcastReceiver? = null
    private fun isAppInForeground(): Boolean {
        return runCatching {
            val appInfo = android.app.ActivityManager.RunningAppProcessInfo()
            android.app.ActivityManager.getMyMemoryState(appInfo)
            appInfo.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }.getOrDefault(true)
    }

    private val backgroundCheck = Runnable {
        if (hostActivities.isEmpty() && !inBackground) {
            inBackground = true
            onLeftApp()
        }
    }

    private val activityCallbacks = object : Application.ActivityLifecycleCallbacks {
        private fun isHost(a: Activity) = a.packageName == app.packageName
        override fun onActivityStarted(activity: Activity) {
            if (!isHost(activity)) return
            hostActivities.add(activity)
            handler.removeCallbacks(backgroundCheck)
            inBackground = false
            applyVideoDisabled()
        }
        override fun onActivityResumed(activity: Activity) {
            if (!isHost(activity)) return
            hostActivities.add(activity)
            handler.removeCallbacks(backgroundCheck)
            inBackground = false
            applyVideoDisabled()
        }
        override fun onActivityStopped(activity: Activity) {
            if (!isHost(activity)) return
            hostActivities.remove(activity)
            // Process importance can still say foreground from inside onActivityStopped.
            if (hostActivities.isEmpty()) {
                handler.removeCallbacks(backgroundCheck)
                handler.postDelayed(backgroundCheck, LEAVE_DELAY_MS)
            }
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }

    init {
        // switching the setting on while playing starts the service, switching it off ends it (the service watches it too)
        scope.launch {
            settings.keepPlayingInBackground.collect {
                if (exo != null) {
                    if (it) startServiceIfEnabled()
                    applyVideoDisabled()
                }
            }
        }
    }

    private fun onLeftApp() {
        if (exo == null) return
        val screenOff = !(app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive ||
            (app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked
        if (TvBackgroundPolicy.pauseWhenLeaving(settings.keepPlayingInBackground.value, screenOff, wantsPlayback)) {
            pause()
        }
        applyVideoDisabled()
    }

    /** Video track off while in the background with background playback on (saves data), on again otherwise */
    private fun applyVideoDisabled() {
        val p = exo ?: return
        val isInteractive = (app.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)?.isInteractive ?: true
        val off = TvBackgroundPolicy.videoDisabled(settings.keepPlayingInBackground.value, inBackground, !isInteractive)
        val params = p.trackSelectionParameters
        if (params.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO) == off) return
        p.trackSelectionParameters = params.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, off).build()
    }

    private fun startServiceIfEnabled() {
        // always: the notification with the controls exists whenever TV plays; the setting only decides
        // whether leaving the app pauses it
        // started from the foreground; Media3 promotes it to a foreground service once the session plays
        runCatching { ContextCompat.startForegroundService(app, Intent(app, TvPlaybackService::class.java)) }
    }

    private fun registerLeaveWatchers() {
        if (!callbacksRegistered) {
            callbacksRegistered = true
            (app as? Application)?.registerActivityLifecycleCallbacks(activityCallbacks)
            inBackground = !isAppInForeground()
        }
        if (screenReceiver == null) {
            val r = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    // The service already owns this player. A display change only affects its video track.
                    // Never issue play() here: intent might have changed before the broadcast arrived.
                    applyVideoDisabled()
                }
            }
            val ok = runCatching {
                // SCREEN_OFF/ON are system implicit broadcasts; NOT_EXPORTED cannot receive them on API 33+.
                ContextCompat.registerReceiver(app, r, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) }, ContextCompat.RECEIVER_EXPORTED)
            }.isSuccess
            if (ok) screenReceiver = r
        }
    }

    private fun unregisterScreenReceiver() {
        screenReceiver?.let { runCatching { app.unregisterReceiver(it) } }
        screenReceiver = null
    }

    /**
     * Plays [channel]. [list] is the list the channel was picked from, used by [next] and [previous]
     * (if it does not contain the channel, next and previous do nothing).
     */
    fun play(channel: TvChannel, list: List<TvChannel> = emptyList()) {
        queue = list
        startChannel(channel)
    }

    /** Switches to the next channel of the list given to [play], wrapping around. False if there is none. */
    fun next(): Boolean = step(1)

    /** Switches to the previous channel of the list given to [play], wrapping around. False if there is none. */
    fun previous(): Boolean = step(-1)

    /** Pauses; the picture stays. */
    fun pause() {
        abandonCoordinator()
        suspendPlaybackRetries()
        exo?.pause()
    }

    private fun suspendPlaybackRetries() {
        wantsPlayback = false
        // Invalidate catalog recovery and preferred-stream lookups that are already suspended.
        generation++
        handler.removeCallbacks(timeout)
        cancelReconnect()
        _buffering.value = false
        _recovering.value = false
    }

    /** Continues after [pause]; reconnects to the live edge. After an error it restarts the channel. */
    fun resume() {
        val channel = _channel.value ?: return
        val p = exo
        if (_error.value != null || p == null || currentStream == null) {
            startChannel(channel)
            return
        }
        wantsPlayback = true
        activateCoordinator()
        if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
            p.seekToDefaultPosition()
            p.prepare()
        }
        startServiceIfEnabled()
        p.play()
        if (p.playbackState == Player.STATE_BUFFERING) {
            handler.removeCallbacks(timeout)
            handler.postDelayed(timeout, TvFailover.READY_TIMEOUT_MS)
        }
    }

    /** Stops, releases the player and the audio focus, and clears the state. */
    fun stop() {
        wantsPlayback = false
        generation++
        handler.removeCallbacks(timeout)
        cancelReconnect()
        currentStream = null
        // the service drops its session when the player flow goes null, before the player is released
        _player.value = null
        exo?.let { runCatching { it.release() } }
        exo = null
        unregisterScreenReceiver()
        _channel.value = null
        _playing.value = false
        _buffering.value = false
        _recovering.value = false
        _error.value = null
        _streamIndex.value = -1
        queue = emptyList()
        deactivateCoordinator()
    }

    // ---------------------------------------------------------------------------------------

    private fun step(delta: Int): Boolean {
        val current = _channel.value ?: return false
        val list = queue
        val i = list.indexOfFirst { it.id == current.id }
        if (i < 0 || list.size < 2) return false
        startChannel(list[((i + delta) % list.size + list.size) % list.size])
        return true
    }

    private fun startChannel(channel: TvChannel) {
        handler.removeCallbacks(timeout)
        cancelReconnect()
        reconnectPolicy.reset()
        currentStream = null
        droppedWhileOffline = false
        val id = ++generation
        tried.clear()
        catalogChecked = channel.isCustom
        wantsPlayback = true
        ordered = emptyList()
        preferredUrl = null
        currentUrl = ""
        _channel.value = channel
        _streamIndex.value = -1
        _error.value = null
        _recovering.value = false
        _playing.value = false
        if (channel.streams.isEmpty() && channel.isCustom) {
            giveUp(TvPlayerError.NO_STREAMS)
            return
        }
        ensurePlayer().stop()
        startServiceIfEnabled()
        _buffering.value = true
        scope.launch {
            val preferred = runCatching { repository.preferredStream(channel.id) }.getOrNull()
            if (generation != id || !wantsPlayback) return@launch
            preferredUrl = preferred
            // the optional extra sources may have been merged into the index after this channel object was made
            val latest = if (channel.isCustom) channel else catalog.index.value?.channel(channel.id) ?: channel
            if (latest.streams.size != channel.streams.size) _channel.value = latest
            ordered = TvFailover.order(latest.streams, preferredUrl, settings.badStreams(), System.currentTimeMillis())
            tryNext(id)
        }
        scope.launch { runCatching { repository.markPlayed(channel.id) } }
        // a catalog older than 24 hours is refreshed quietly, playback does not wait for it
        if (!channel.isCustom && queryOnline()) catalog.refreshInBackgroundIfStale()
    }

    private fun tryNext(id: Int) {
        if (generation != id || !wantsPlayback) return
        when (val d = TvFailover.next(ordered, tried, catalogChecked)) {
            is TvFailover.Decision.TryStream -> startStream(d.stream)
            TvFailover.Decision.CheckCatalog -> {
                if (currentStream != null && !queryOnline()) {
                    // offline: no catalog check, wait for the network and retry the same stream
                    enterWait()
                    return
                }
                _recovering.value = true
                _buffering.value = true
                scope.launch {
                    val result = runCatching { catalog.refreshStreams() }.getOrDefault(TvRefreshResult.FAILED)
                    runCatching { catalog.refreshExtras(force = true) }
                    if (generation != id || !wantsPlayback) return@launch
                    catalogChecked = true
                    val fresh = _channel.value?.let { catalog.index.value?.channel(it.id) }
                    if (fresh != null && (result == TvRefreshResult.UPDATED || fresh.streams != _channel.value?.streams)) {
                        _channel.value = fresh
                        ordered = TvFailover.order(fresh.streams, preferredUrl, settings.badStreams(), System.currentTimeMillis())
                    }
                    tryNext(id)
                }
            }
            TvFailover.Decision.GiveUp -> {
                if (ordered.isNotEmpty() && currentStream != null && !TvReconnectDecision.giveUpAsError(queryOnline())) {
                    enterWait()
                } else {
                    giveUp(if (ordered.isEmpty()) TvPlayerError.NO_STREAMS else TvPlayerError.ALL_STREAMS_FAILED)
                }
            }
        }
    }

    private fun startStream(stream: TvStream, retry: Boolean = false) {
        val p = ensurePlayer()
        tried.add(stream.url)
        currentUrl = stream.url
        currentStream = stream
        if (!retry) {
            everReady = false
            droppedWhileOffline = false
            reconnectPolicy.reset()
        }
        liveWindowRetried = false
        _streamIndex.value = _channel.value?.streams?.indexOfFirst { it.url == stream.url } ?: -1
        httpFactory.setUserAgent(stream.userAgent.ifBlank { DEFAULT_USER_AGENT })
        httpFactory.setDefaultRequestProperties(
            if (stream.referrer.isNotBlank()) mapOf("Referer" to stream.referrer) else emptyMap()
        )
        val item = MediaItem.Builder()
            .setUri(stream.url)
            .setMediaId(_channel.value?.id ?: stream.url)
            // shown by the notification, the lock screen and Bluetooth displays
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(_channel.value?.name)
                    .setArtist(app.getString(I18nR.string.au15_tvbg_live))
                    .setArtworkUri(_channel.value?.logoUrl?.takeIf { it.startsWith("http") }?.let { android.net.Uri.parse(it) })
                    .build()
            )
            .apply {
                val lower = stream.url.lowercase()
                when {
                    ".m3u8" in lower -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    ".mpd" in lower -> setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }
            .build()
        _buffering.value = true
        p.setMediaItem(item)
        activateCoordinator()
        p.prepare()
        p.playWhenReady = true
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, TvFailover.READY_TIMEOUT_MS)
    }

    private fun onStreamFailed() {
        handler.removeCallbacks(timeout)
        val url = currentUrl
        if (url.isEmpty()) return
        // already waiting for the network: late errors of the dead connection change nothing
        if (!wantsPlayback || _waiting.value) return
        when (TvReconnectDecision.afterFailure(reconnectPolicy, queryOnline(), everReady || droppedWhileOffline, MAX_RECONNECTS)) {
            TvReconnectDecision.Action.WAIT_FOR_NETWORK -> enterWait()
            TvReconnectDecision.Action.RETRY_SAME -> {
                // it played before (or was cut by going offline): reconnect to the same stream with backoff
                startReconnecting()
                _waiting.value = false
                handler.removeCallbacks(retryRunnable)
                handler.postDelayed(retryRunnable, reconnectPolicy.delayMs(true) ?: 1_000L)
            }
            TvReconnectDecision.Action.FAIL_OVER -> {
                cancelReconnect()
                settings.markBad(url)
                runCatching { exo?.stop() }
                tryNext(generation)
            }
        }
    }

    private fun queryOnline(): Boolean {
        val cm = connectivity ?: return true
        return runCatching {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            TvReconnectDecision.isOnline(
                hasNetwork = caps != null,
                hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
                validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            )
        }.getOrDefault(true)
    }

    /** Starts the reconnect state (spinner, service stays alive) and listens to the default network until it ends */
    private fun startReconnecting() {
        handler.removeCallbacks(timeout)
        _reconnecting.value = true
        _buffering.value = true
        _playing.value = false
        if (!netCallbackRegistered) {
            netCallbackRegistered = runCatching { connectivity?.registerDefaultNetworkCallback(netCallback) }.isSuccess &&
                connectivity != null
        }
    }

    /** Offline: nothing is tried or marked, the stream is retried as soon as the network is back */
    private fun enterWait() {
        droppedWhileOffline = true
        handler.removeCallbacks(retryRunnable)
        _error.value = null
        _recovering.value = false
        startReconnecting()
        _waiting.value = true
    }

    private fun onNetworkChanged() {
        if (!_reconnecting.value) return
        val online = queryOnline()
        if (online && _waiting.value) {
            _waiting.value = false
            handler.removeCallbacks(retryRunnable)
            handler.post(retryRunnable) // back online: the same stream, right away
        } else if (!online && !_waiting.value) {
            handler.removeCallbacks(retryRunnable)
            handler.removeCallbacks(timeout)
            droppedWhileOffline = true
            _waiting.value = true
        }
    }

    private fun retryCurrent() {
        if (!_reconnecting.value) return
        val stream = currentStream
        if (stream == null) {
            cancelReconnect()
            return
        }
        if (!queryOnline()) {
            _waiting.value = true
            return
        }
        startStream(stream, retry = true)
    }

    /** Ends the reconnect state without touching the player (user stop / pause / switch, or the stream plays again) */
    private fun cancelReconnect() {
        handler.removeCallbacks(retryRunnable)
        if (netCallbackRegistered) {
            netCallbackRegistered = false
            runCatching { connectivity?.unregisterNetworkCallback(netCallback) }
        }
        _reconnecting.value = false
        _waiting.value = false
    }

    private fun giveUp(reason: TvPlayerError) {
        cancelReconnect()
        handler.removeCallbacks(timeout)
        runCatching { exo?.stop() }
        _error.value = reason
        _recovering.value = false
        _buffering.value = false
        _playing.value = false
        abandonCoordinator()
    }

    private fun ensurePlayer(): ExoPlayer {
        exo?.let { return it }
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val p = ExoPlayer.Builder(app, de.mm20.launcher2.comms.media.MediaDecoderPack.renderersFactory(app))
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(app, httpFactory)))
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            // ExoPlayer holds the lock only while it is playing
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        p.addListener(listener)
        exo = p
        registerLeaveWatchers()
        applyVideoDisabled()
        _player.value = p
        return p
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_READY -> {
                    handler.removeCallbacks(timeout)
                    _buffering.value = false
                    reconnectPolicy.onReady()
                    droppedWhileOffline = false
                    if (_reconnecting.value) cancelReconnect()
                    if (!everReady) {
                        everReady = true
                        _recovering.value = false
                        settings.clearBad(currentUrl)
                    }
                }
                Player.STATE_BUFFERING -> {
                    _buffering.value = wantsPlayback
                    // a picture that played and then stalls for too long counts as a lost connection
                    if (wantsPlayback && everReady && !_reconnecting.value) {
                        handler.removeCallbacks(timeout)
                        handler.postDelayed(timeout, STALL_TIMEOUT_MS)
                    }
                }
                Player.STATE_ENDED -> if (currentUrl.isNotEmpty()) onStreamFailed()
                else -> _buffering.value = _reconnecting.value
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playing.value = isPlaying
            if (isPlaying) coordinatorOwner?.let(PlaybackCoordinator::onVideoStarted)
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = exo
            if (!wantsPlayback) return
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && p != null && !liveWindowRetried) {
                liveWindowRetried = true
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            onStreamFailed()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // an explicit pause ends the reconnect loop (our own retries never switch playWhenReady off)
            if (!playWhenReady && _reconnecting.value) {
                cancelReconnect()
                _buffering.value = false
            }
            if (!playWhenReady && (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            ) {
                // Don't retry after another player takes focus or after headphones are unplugged.
                suspendPlaybackRetries()
                abandonCoordinator()
            }
        }
    }

    private fun activateCoordinator() {
        if (coordinatorOwner != null) return
        coordinatorOwner = android.os.SystemClock.elapsedRealtimeNanos().also(PlaybackCoordinator::onVideoRequested)
    }

    private fun abandonCoordinator() {
        val owner = coordinatorOwner ?: return
        coordinatorOwner = null
        PlaybackCoordinator.onVideoSuperseded(owner)
    }

    private fun deactivateCoordinator() {
        val owner = coordinatorOwner ?: return
        coordinatorOwner = null
        PlaybackCoordinator.onVideoStopped(app, owner)
    }

    companion object {
        const val DEFAULT_USER_AGENT = "Telos TV"
        private const val MAX_RECONNECTS = 3
        private const val STALL_TIMEOUT_MS = 15_000L
        private const val LEAVE_DELAY_MS = 700L
    }
}
