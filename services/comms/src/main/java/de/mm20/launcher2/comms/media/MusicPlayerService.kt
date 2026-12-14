package de.mm20.launcher2.comms.media

import androidx.media3.common.util.UnstableApi
import androidx.media3.common.AudioAttributes
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Plays the local music library. Media3 takes care of the notification and lock screen controls. */
@UnstableApi
class MusicPlayerService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var scrobbler: de.mm20.launcher2.comms.scrobble.ScrobbleTracker? = null
    private val handler = Handler(Looper.getMainLooper())
    private val restoreGate = MusicQueueRestoreGate()
    private var destroyed = false
    private var applyingRestore = false
    private var snapshotRevision = 0L
    private var stoppingAfterSave = false

    // Nothing keeps the service (and the decoder) alive after music has been paused for a while
    private val idleStop: Runnable = Runnable {
        val p = mediaSession?.player
        if (PlaybackCoordinator.isWaiting(this, PlaybackCoordinator.KIND_MUSIC)) {
            handler.postDelayed(idleStop, IDLE_STOP_MS) // a video paused the music, it may continue
        } else if (p?.isPlaying != true && p?.playWhenReady != true && !stoppingAfterSave) {
            val savedRevision = p?.let(::saveState)
            if (savedRevision == null || p == null) {
                pauseAllPlayersAndStopSelf()
            } else {
                val savedCount = p.mediaItemCount
                val savedIndex = p.currentMediaItemIndex
                val savedPosition = p.currentPosition
                val savedTimeline = p.currentTimeline
                val savedShuffle = p.shuffleModeEnabled
                val savedRepeat = p.repeatMode
                stoppingAfterSave = true
                MusicQueueStore.afterWrites {
                    stoppingAfterSave = false
                    if (!destroyed) {
                        val current = mediaSession?.player
                        val waiting = PlaybackCoordinator.isWaiting(this, PlaybackCoordinator.KIND_MUSIC)
                        val unchanged = current != null && current.currentTimeline === savedTimeline && current.mediaItemCount == savedCount &&
                            current.currentMediaItemIndex == savedIndex && current.currentPosition == savedPosition &&
                            current.shuffleModeEnabled == savedShuffle && current.repeatMode == savedRepeat
                        if (current != null && MusicQueueStopPolicy.mayStop(savedRevision, snapshotRevision,
                                current.isPlaying, current.playWhenReady, waiting, unchanged)) {
                            pauseAllPlayersAndStopSelf()
                        } else if (current?.isPlaying != true) {
                            handler.removeCallbacks(idleStop)
                            handler.postDelayed(idleStop, IDLE_STOP_MS)
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(androidx.media3.session.DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(MediaPlaybackNotifications.MUSIC).build().apply { setSmallIcon(de.mm20.launcher2.search.VirtualAppAppearance.glyph("telos_music_app")!!) })
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this, MediaDecoderPack.renderersFactory(this))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            // keeps the CPU (and for a stream the Wi-Fi) awake while playing with the screen off
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            private var effectSession = -1
            private val historyOccurrence = MusicPlayOccurrence()
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                MediaAudioFx.detachFromSession(effectSession)
                PlaybackSpectrum.detach(effectSession)
                effectSession = audioSessionId
                MediaAudioFx.attachToSession(audioSessionId)
                PlaybackSpectrum.attach(audioSessionId)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                handler.removeCallbacks(idleStop)
                if (!isPlaying) {
                    handler.postDelayed(idleStop, IDLE_STOP_MS)
                    saveState(player) // position is only written when playback stops
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                    PlaybackCoordinator.onFocusLoss(this@MusicPlayerService, PlaybackCoordinator.KIND_MUSIC)
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                restoreGate.onTimeline(timeline.windowCount)
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (!player.isPlaying) saveState(player)
            }

            override fun onEvents(player: Player, events: Player.Events) {
                val trackId = player.currentMediaItem?.mediaId?.toLongOrNull()
                if (historyOccurrence.shouldRecord(events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION), player.isPlaying, trackId != null)) {
                    MusicHistory.recordAsync(applicationContext, requireNotNull(trackId))
                }
                if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                    )
                ) saveState(player)
            }
        })
        restoreState(player)
        PlaybackCoordinator.register(
            PlaybackCoordinator.KIND_MUSIC,
            PlaybackCoordinator.Participant(
                isPlaying = { player.isPlaying || player.playWhenReady },
                pause = { player.pause() },
                resume = { if (player.mediaItemCount > 0) player.play() },
            )
        )
        handler.postDelayed(idleStop, IDLE_STOP_MS)
        mediaSession = MediaSession.Builder(this, player)
            .setId("telos_music") // Media3 throws "Session ID must be unique" when radio (default id) is alive in the same process
            .setCallback(de.mm20.launcher2.comms.media.HeadsetPlayback.callback(this))
            .setBitmapLoader(AlbumArtBitmapLoader(this))
            .setSessionActivity(MediaPlaybackNotifications.open(this, "music", MediaPlaybackNotifications.MUSIC))
            .build()
        mediaSession?.let { de.mm20.launcher2.comms.media.HeadsetPlayback.register(it, de.mm20.launcher2.comms.media.HeadsetPlayback.Source.Music) }
        MusicSleepTimer.onExpire = { player.pause() }
        scrobbler = runCatching { de.mm20.launcher2.comms.scrobble.ScrobbleTracker(this, player).also { it.attach() } }.getOrNull()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    // ---- queue, shuffle and repeat survive the service being stopped ----

    private fun saveState(player: Player): Long? {
        if (applyingRestore) return null
        return runCatching {
            val count = player.mediaItemCount
            if (!restoreGate.maySave(count)) return null
            // MediaItem is immutable. Only copy references on the player thread; serialization and disk I/O run elsewhere.
            val items = List(count) { player.getMediaItemAt(it) }
            MusicQueueStore.save(applicationContext, CapturedMusicQueue(items, player.currentMediaItemIndex,
                player.currentPosition.coerceAtLeast(0L), player.shuffleModeEnabled, player.repeatMode))
            ++snapshotRevision
        }.getOrNull()
    }

    private fun restoreState(player: Player) {
        MusicQueueStore.load(applicationContext) { saved ->
            if (destroyed || !restoreGate.mayRestore(player.mediaItemCount)) return@load
            if (saved == null || saved.items.isEmpty()) return@load
            runCatching {
                val requestedPlay = player.playWhenReady
                applyingRestore = true
                try {
                    player.shuffleModeEnabled = saved.shuffle
                    player.repeatMode = saved.repeat
                    player.setMediaItems(saved.items, saved.currentIndex, saved.position)
                    player.prepare()
                    // Startup remains paused unless the user explicitly requested playback while loading.
                    player.playWhenReady = requestedPlay
                } finally { applyingRestore = false }
                saveState(player) // Promote an older fallback after successful restoration.
            }
        }
    }

    override fun onDestroy() {
        destroyed = true
        mediaSession?.let(de.mm20.launcher2.comms.media.HeadsetPlayback::unregister)
        PlaybackCoordinator.unregister(PlaybackCoordinator.KIND_MUSIC)
        mediaSession?.player?.let { saveState(it) }
        handler.removeCallbacks(idleStop)
        scrobbler?.release()
        scrobbler = null
        MusicSleepTimer.onExpire = null
        MusicSleepTimer.cancel() // no timer without a player to stop
        mediaSession?.run {
            MediaAudioFx.detachFromSession((player as? ExoPlayer)?.audioSessionId ?: -1); player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private companion object {
        const val IDLE_STOP_MS = 5 * 60 * 1000L
    }
}
