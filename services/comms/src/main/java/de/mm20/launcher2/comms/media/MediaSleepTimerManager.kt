package de.mm20.launcher2.comms.media

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MediaSleepTimerState(val remainingMs: Long, val durationMs: Long, val presetMinutes: Int?)

/** The media playback services and the in-process video player share one timer on Main. */
class MediaSleepTimerManager(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notification = MediaSleepTimerNotification(context)
    private val players = linkedMapOf<Player, () -> Unit>()
    private val faded = mutableMapOf<Player, MediaSleepFade>()
    private val _state = MutableStateFlow<MediaSleepTimerState?>(null)
    val state = _state.asStateFlow()
    private val _canEndTrack = MutableStateFlow(false)
    val canEndTrack = _canEndTrack.asStateFlow()
    private val _endsAt = MutableStateFlow(0L)
    val endsAt = _endsAt.asStateFlow()

    private var job: Job? = null
    private var deadline: MediaSleepDeadline? = null
    private var end: EndTrack? = null
    private var cleanup = false
    private var preset: Int? = null
    private var announcedSecond = -1L

    private data class EndTrack(val player: Player, val initialDurationMs: Long)

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            _canEndTrack.value = currentTrack() != null
        }
    }

    fun attach(player: Player, stop: () -> Unit = player::stop) {
        checkMain()
        if (players.put(player, stop) == null) player.addListener(listener)
        _canEndTrack.value = currentTrack() != null
    }

    fun detach(player: Player) {
        checkMain()
        if (players.remove(player) != null) player.removeListener(listener)
        restoreVolume(player)
        if (end?.player === player) cancel()
        _canEndTrack.value = currentTrack() != null
    }

    fun start(minutes: Int, releaseStreams: Boolean = false) {
        checkMain()
        val duration = minutes.coerceIn(1, 180) * 60_000L
        cancel()
        deadline = MediaSleepDeadline(SystemClock.elapsedRealtime() + duration, duration)
        preset = minutes
        cleanup = releaseStreams
        runTimer()
    }

    fun isEndingTrack(player: Player): Boolean = end?.player === player

    fun startAtEnd(releaseStreams: Boolean) {
        checkMain()
        val player = currentTrack() ?: return
        val remaining = remainingTrack(player)
        cancel()
        cleanup = releaseStreams
        end = EndTrack(player, remaining)
        player.addListener(endListener)
        runTimer()
    }

    fun extend() {
        checkMain()
        val time = SystemClock.elapsedRealtime()
        val current = deadline ?: end?.let {
            MediaSleepDeadline(time + remainingTrack(it.player), it.initialDurationMs)
        } ?: return
        end?.player?.removeListener(endListener)
        end = null
        preset = null
        deadline = current.extend(600_000L)
        faded.keys.toList().forEach(::restoreVolume)
        update()
    }

    fun cancel() {
        checkMain()
        clear()
        faded.keys.toList().forEach(::restoreVolume)
    }

    private val endListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                finish()
            } else {
                cancel()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && end != null) finish()
        }
    }

    private fun runTimer() {
        update()
        if (_state.value != null) job = scope.launch {
            while (true) {
                delay(if ((_state.value?.remainingMs ?: 0L) <= SLEEP_FADE_MS) 150L else 750L)
                update()
            }
        }
    }

    private fun update() {
        val fixed = deadline
        val item = end
        val remaining = fixed?.remaining(SystemClock.elapsedRealtime()) ?: item?.let { remainingTrack(it.player) } ?: return
        if (remaining <= 0) {
            finish()
            return
        }
        // Also restore a source that changed playback while this timer is running.
        for (player in players.keys.toList()) {
            val playing = player.playWhenReady && (item == null || item.player == player)
            if (remaining < SLEEP_FADE_MS && playing && player.isCommandAvailable(Player.COMMAND_SET_VOLUME)) {
                val fade = faded.getOrPut(player) { MediaSleepFade(player.volume) }
                player.volume = fade.next(remaining, player.volume)
            } else {
                restoreVolume(player)
            }
        }
        val state = MediaSleepTimerState(remaining, fixed?.durationMs ?: item!!.initialDurationMs, preset)
        _state.value = state
        val second = (remaining + 999) / 1000
        if (second != announcedSecond) {
            announcedSecond = second
            // The existing radio UI consumes a wall clock projected from the monotonic timer.
            _endsAt.value = System.currentTimeMillis() + remaining
            notification.show(formatSleepTimer(remaining))
        }
    }

    private fun finish() {
        val item = end?.player
        val release = cleanup
        val targets = players.entries.filter { (player, _) ->
            if (item != null) player === item else player.playWhenReady || player in faded ||
                (release && player.playbackState in Player.STATE_BUFFERING..Player.STATE_READY)
        }.map { it.key to it.value }
        clear()
        for ((player, stop) in targets) {
            player.pause()
            restoreVolume(player)
            if (release) stop()
        }
        faded.keys.toList().forEach(::restoreVolume)
    }

    private fun clear() {
        job?.cancel()
        job = null
        end?.player?.removeListener(endListener)
        deadline = null
        end = null
        _state.value = null
        _endsAt.value = 0
        announcedSecond = -1
        notification.hide()
    }

    private fun restoreVolume(player: Player) {
        val fade = faded.remove(player) ?: return
        if (player.isCommandAvailable(Player.COMMAND_SET_VOLUME)) player.volume = fade.restore(player.volume)
    }

    private fun currentTrack(): Player? = players.keys.lastOrNull {
        it.playWhenReady && !it.isCurrentMediaItemLive && it.duration > 0 && remainingTrack(it) > 0
    }

    private fun remainingTrack(player: Player): Long =
        ((player.duration - player.currentPosition).coerceAtLeast(0) /
            player.playbackParameters.speed.coerceAtLeast(.1f)).toLong()

    private fun checkMain() = check(Looper.myLooper() == Looper.getMainLooper())
}

fun formatSleepTimer(remainingMs: Long): String {
    val seconds = (remainingMs + 999) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

internal const val SLEEP_FADE_MS = 20_000L

internal data class MediaSleepDeadline(val at: Long, val durationMs: Long) {
    fun remaining(now: Long) = (at - now).coerceAtLeast(0L)
    fun extend(by: Long) = copy(at = at + by, durationMs = durationMs + by)
}

internal class MediaSleepFade(private var volume: Float) {
    private var last = volume
    fun next(remaining: Long, current: Float): Float {
        restore(current)
        last = volume * (remaining.toFloat() / SLEEP_FADE_MS).coerceIn(0f, 1f)
        return last
    }

    fun restore(current: Float): Float {
        if (current != last) volume = current
        return volume
    }
}
