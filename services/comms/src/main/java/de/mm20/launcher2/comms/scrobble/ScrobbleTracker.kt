package de.mm20.launcher2.comms.scrobble

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Follows the music player and reports to the scrobbling services that are switched on: the track
 * that is playing right now, and a scrobble once half of the track (at most 4 minutes) was played.
 * Scrobbles that cannot be sent (no network) are kept and sent later.
 */
class ScrobbleTracker(
    private val context: Context,
    private val player: Player,
    private val source: Source = Source.Music,
) : Player.Listener {

    enum class Source { Music, YouTube }

    private val handler = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()
    private val settings = context.getSharedPreferences("scrobble", Context.MODE_PRIVATE)
    private val settingsGeneration = AtomicLong()
    private val settingsLock = Any()
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (scrobbleConfigChanged(key)) synchronized(settingsLock) { settingsGeneration.incrementAndGet(); cachedConfig = null }
    }
    private val senderSource get() = if (source == Source.YouTube) ScrobbleSource.YouTube else ScrobbleSource.Music

    private var trackKey: String? = null
    private var track: ScrobbleTrack? = null
    private val playbackClock = ScrobblePlaybackClock()
    private var nowPlayingSent = false
    private var scrobbled = false

    private val tick = object : Runnable {
        override fun run() {
            // scrobbling is a side task: nothing in it may take the player service down
            runCatching {
                accumulate()
                check()
            }
            if (player.isPlaying) handler.postDelayed(this, 5000)
        }
    }

    fun attach() {
        settings.registerOnSharedPreferenceChangeListener(settingsListener)
        player.addListener(this)
        loadTrack(player.currentMediaItem)
        if (player.isPlaying) handler.postDelayed(tick, 1500)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        player.removeListener(this)
        settings.unregisterOnSharedPreferenceChangeListener(settingsListener)
        network.shutdown()
    }

    private fun loadTrack(item: MediaItem?) {
        trackKey = item?.mediaId
        val m = item?.mediaMetadata
        val rawTitle = m?.title?.toString().orEmpty()
        val rawArtist = m?.artist?.toString().orEmpty()
        val parsed = if (rawArtist.isNotBlank() && rawTitle.isNotBlank()) rawArtist to rawTitle
            else RadioTitle.parse(rawTitle, rawArtist, "")
                ?: if (source == Source.YouTube && rawTitle.isNotBlank()) "YouTube Music" to rawTitle else null
        track = if (item != null && parsed != null) {
            ScrobbleTrack(
                artist = parsed.first,
                title = parsed.second,
                album = m?.albumTitle?.toString().orEmpty(),
                durationSeconds = (player.duration.takeIf { it > 0 } ?: 0L).div(1000).toInt(),
                player = if (source == Source.YouTube) "Telos YouTube Music" else "Telos Music",
            )
        } else null
        playbackClock.reset(SystemClock.elapsedRealtime(), player.isPlaying)
        nowPlayingSent = false
        scrobbled = false
    }

    // the saved logins are decrypted with the Keystore: not on every 5 s tick on the main thread
    @Volatile private var cachedConfig: ScrobbleConfig? = null
    private var cachedAt = 0L

    private fun config(): ScrobbleConfig {
        val now = SystemClock.elapsedRealtime()
        val generation = synchronized(settingsLock) {
            cachedConfig?.let { if (now - cachedAt < 30_000L) return it }
            settingsGeneration.get()
        }
        val loaded = runCatching { Scrobblers.load(context) }.getOrNull() ?: ScrobbleConfig()
        synchronized(settingsLock) {
            if (generation == settingsGeneration.get()) { cachedConfig = loaded; cachedAt = now }
        }
        return loaded
    }

    private fun accumulate() {
        playbackClock.update(SystemClock.elapsedRealtime(), player.isPlaying)
    }

    private fun check(allowNowPlaying: Boolean = true, allowCurrentDuration: Boolean = true) {
        val t = track ?: return
        val cfg = config()
        val sourceOn = when (source) {
            Source.Music -> cfg.musicEnabled
            Source.YouTube -> cfg.youtubeEnabled
        }
        if (!sourceOn || !cfg.any) return
        // the duration is known once playback started
        val durationSeconds = if (t.durationSeconds > 0) t.durationSeconds
            else if (allowCurrentDuration) (player.duration.takeIf { it > 0 } ?: 0L).div(1000).toInt() else 0
        val withDuration = if (durationSeconds != t.durationSeconds) t.copy(durationSeconds = durationSeconds).also { track = it } else t
        if (allowNowPlaying && !nowPlayingSent && player.isPlaying) {
            nowPlayingSent = true
            network.execute {
                de.mm20.launcher2.base.contained("scrobble") {
                    ScrobbleSender.nowPlaying(context, withDuration, senderSource)
                    ScrobbleSender.flush(context, senderSource) // a good moment to retry the queue
                }
            }
        }
        val threshold = minOf(240_000L, withDuration.durationSeconds * 500L)
        if (!scrobbled && withDuration.durationSeconds >= 30 && playbackClock.playedMs >= threshold) {
            scrobbled = true
            val stamped = withDuration.copy(timestampSeconds = System.currentTimeMillis() / 1000 - playbackClock.playedMs / 1000)
            network.execute { de.mm20.launcher2.base.contained("scrobble") { ScrobbleSender.submit(context, stamped, senderSource) } }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        playbackClock.update(SystemClock.elapsedRealtime(), isPlaying)
        // the threshold may have been reached since the last tick
        if (!isPlaying) runCatching { check() }
        handler.removeCallbacks(tick)
        if (isPlaying) {
            handler.postDelayed(tick, 1500)
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        playbackClock.update(SystemClock.elapsedRealtime(), false)
        // The player already points at the new item; its duration and status belong to that item.
        runCatching { check(allowNowPlaying = false, allowCurrentDuration = false) }
        loadTrack(mediaItem)
        handler.removeCallbacks(tick)
        if (player.isPlaying) {
            handler.postDelayed(tick, 1500)
        }
    }
}
