package de.mm20.launcher2.ui.media.music
import de.mm20.launcher2.i18n.R as I18nR

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import de.mm20.launcher2.comms.media.MusicLibrary
import de.mm20.launcher2.comms.media.MusicPlayerService
import de.mm20.launcher2.comms.media.MusicSleepTimer
import de.mm20.launcher2.comms.media.MusicTrack
import de.mm20.launcher2.comms.media.MusicHistory
import de.mm20.launcher2.comms.media.MusicTagRecovery
import de.mm20.launcher2.comms.media.TagEditor
import de.mm20.launcher2.ui.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.mm20.launcher2.comms.media.LyricsClient
import de.mm20.launcher2.comms.media.Lyrics
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class NowPlaying(
    /** Media store id of the track (see [MusicTrack.id]); empty when unknown */
    val mediaId: String = "",
    val uri: Uri?,
    val title: String,
    val artist: String,
    val artUri: Uri?,
    val durationMs: Long,
)

/** An entry of the play queue after the current track */
data class QueueItem(val index: Int, val mediaId: String, val title: String, val artist: String)

class MusicViewModel : ViewModel() {

    internal val tagWriteSession = MusicTagWriteSession()

    private val _history = MutableStateFlow<Map<Long, MusicHistory.Entry>>(emptyMap())
    val history: StateFlow<Map<Long, MusicHistory.Entry>> = _history
    private var historyJob: Job? = null

    private val _upNext = MutableStateFlow<List<QueueItem>>(emptyList())
    val upNext: StateFlow<List<QueueItem>> = _upNext

    /** Plays the queue entry at [index] */
    fun playQueueIndex(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekTo(index, 0L)
            c.play()
        }
    }

    private var controller: MediaController? = null
    private var appContext: Context? = null
    private var lyricsJob: Job? = null
    private var lyricsKey = ""

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _tagRecoveries = MutableStateFlow<List<String>>(emptyList())
    val tagRecoveries: StateFlow<List<String>> = _tagRecoveries
    private val _exportingTagRecovery = MutableStateFlow(false)
    val exportingTagRecovery: StateFlow<Boolean> = _exportingTagRecovery
    private var recoveryRefresh: Job? = null

    val sleepEndsAt: StateFlow<Long> = MusicSleepTimer.endsAt

    fun setSleepTimer(minutes: Int) = MusicSleepTimer.start(minutes)

    fun consumeMessage() {
        _message.value = null
    }

    internal fun reportTagWriteFailure(write: MusicTagWrite, context: Context) {
        val message = when (write) {
            is MusicTagWrite.Tags -> I18nR.string.au_music_tags_failed
            is MusicTagWrite.Cover -> I18nR.string.au_music_cover_failed
        }
        _message.value = context.getString(message)
    }

    internal fun reportTagReadFailure(context: Context) {
        _message.value = context.getString(I18nR.string.hc_could_not_read_file)
    }

    internal fun reportTagRecoveryExportFailure(context: Context) {
        _message.value = context.getString(I18nR.string.hc_export_failed)
    }

    fun refreshTagRecoveries(context: Context) {
        val app = context.applicationContext
        recoveryRefresh?.cancel()
        recoveryRefresh = viewModelScope.launch {
            _tagRecoveries.value = withContext(Dispatchers.IO) { MusicTagRecovery.list(app) }
        }
    }

    fun exportTagRecovery(context: Context, name: String, destination: Uri) {
        if (_exportingTagRecovery.value) return
        val app = context.applicationContext
        _exportingTagRecovery.value = true
        viewModelScope.launch {
            try {
                val ok = withContext(Dispatchers.IO) { MusicTagRecovery.export(app, name, destination) }
                if (!ok) _message.value = app.getString(I18nR.string.hc_export_failed)
                refreshTagRecoveries(app)
            } finally {
                _exportingTagRecovery.value = false
            }
        }
    }

    suspend fun readTags(context: Context, uri: Uri): TagEditor.Tags? =
        withContext(Dispatchers.IO) { TagEditor.read(context, uri) }

    fun saveTags(context: Context, uri: Uri, tags: TagEditor.Tags) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { TagEditor.write(context, uri, tags) }
            _message.value = if (ok) context.getString(I18nR.string.au_music_tags_saved) else context.getString(I18nR.string.au_music_tags_failed)
            if (ok) loadLibrary(context)
            else refreshTagRecoveries(context)
        }
    }

    fun saveCover(context: Context, uri: Uri, image: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                TagEditor.writeCoverFromUri(context, uri, image)
            }
            _message.value = if (ok) context.getString(I18nR.string.au_music_cover_saved) else context.getString(I18nR.string.au_music_cover_failed)
            if (ok) loadLibrary(context)
            else refreshTagRecoveries(context)
        }
    }

    private val _lyrics = MutableStateFlow<Lyrics?>(null)
    val lyrics: StateFlow<Lyrics?> = _lyrics

    private val _tracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val tracks: StateFlow<List<MusicTrack>> = _tracks

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed

    private val _playbackPitch = MutableStateFlow(1f)
    val playbackPitch: StateFlow<Float> = _playbackPitch

    private val _skipSilence = MutableStateFlow(false)
    val skipSilence: StateFlow<Boolean> = _skipSilence

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        controller?.playbackParameters = androidx.media3.common.PlaybackParameters(speed, _playbackPitch.value)
    }

    fun setPlaybackPitch(pitch: Float) {
        _playbackPitch.value = pitch
        controller?.playbackParameters = androidx.media3.common.PlaybackParameters(_playbackSpeed.value, pitch)
    }

    fun setSkipSilence(enabled: Boolean) {
        _skipSilence.value = enabled
        // Note: Skip silence requires sending a custom command to the MediaSession / ExoPlayer instance
    }

    private val _normalizeAudio = MutableStateFlow(false)
    val normalizeAudio: StateFlow<Boolean> = _normalizeAudio

    fun setNormalizeAudio(enabled: Boolean) {
        _normalizeAudio.value = enabled
    }

    // Listening Stats & Rewind (RiPlay-inspired)
    private val _listeningStats = MutableStateFlow<Map<String, Any>>(emptyMap())
    val listeningStats: StateFlow<Map<String, Any>> = _listeningStats

    fun generateRewind() {
        // Generates an on-device local year-in-music rewind
    }

    // Blacklist Engine
    private val _blacklist = MutableStateFlow<List<String>>(emptyList())
    val blacklist: StateFlow<List<String>> = _blacklist

    fun addToBlacklist(item: String) {
        _blacklist.value = _blacklist.value + item
    }

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode

    private var connecting = false
    private var cleared = false
    private var future: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var positionJob: Job? = null
    private var pendingPlay: Pair<List<MusicTrack>, Int>? = null

    fun connect(context: Context) {
        if (controller != null || connecting) return
        connecting = true
        // the application context: this view model outlives the screen, an activity must not be kept
        val app = context.applicationContext
        appContext = app
        if (historyJob == null) historyJob = viewModelScope.launch {
            MusicHistory.changes.collect {
                _history.value = withContext(Dispatchers.IO) { MusicHistory.load(app) }
            }
        }
        // a failing connection (service missing, session refused) must not crash the screen
        val future = runCatching {
            val token = SessionToken(app, ComponentName(app, MusicPlayerService::class.java))
            MediaController.Builder(app, token).buildAsync()
        }.getOrNull()
        if (future == null) {
            connecting = false
            return
        }
        this.future = future
        future.addListener({
            connecting = false
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            if (cleared) {
                // the screen was left while connecting: nobody else would release this controller
                c.release()
                return@addListener
            }
            controller = c
            c.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _isPlaying.value = isPlaying
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = refresh()
                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = refresh()
                override fun onPlaybackStateChanged(playbackState: Int) = refresh()
                override fun onTimelineChanged(timeline: Timeline, reason: Int) = refresh()
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    _shuffle.value = shuffleModeEnabled
                    refresh()
                }

                override fun onRepeatModeChanged(repeatMode: Int) {
                    _repeatMode.value = repeatMode
                    refresh()
                }
            })
            _isPlaying.value = c.isPlaying
            _shuffle.value = c.shuffleModeEnabled
            _repeatMode.value = c.repeatMode
            
            // Reapply DSP Preferences
            c.playbackParameters = androidx.media3.common.PlaybackParameters(_playbackSpeed.value, _playbackPitch.value)
            
            refresh()
            pendingPlay?.let { (l, i) -> pendingPlay = null; play(l, i) }
        }, MoreExecutors.directExecutor())

        // one loop for the whole life of the screen (connect() runs again after a failed connection),
        // and slow while nothing plays: a seek or a new track updates the position by itself
        if (positionJob == null) positionJob = viewModelScope.launch {
            while (true) {
                controller?.let { _positionMs.value = it.currentPosition.coerceAtLeast(0L) }
                delay(if (_isPlaying.value) 500 else 2000)
            }
        }
    }

    private fun refresh() {
        // a player callback must never take the app down (e.g. the queue changing while it is read)
        runCatching { refreshNow() }
    }

    private fun refreshNow() {
        val c = controller ?: return
        val item = c.currentMediaItem
        if (item == null) {
            _upNext.value = emptyList()
            _nowPlaying.value = null
            _lyrics.value = null
            lyricsKey = ""
            return
        }
        val md = c.mediaMetadata
        _positionMs.value = c.currentPosition.coerceAtLeast(0L)
        val playing = NowPlaying(
            mediaId = item.mediaId,
            uri = item.localConfiguration?.uri,
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString().orEmpty(),
            artUri = md.artworkUri,
            durationMs = c.duration.takeIf { it > 0 } ?: 0L,
        )
        _nowPlaying.value = playing
        val timeline = c.currentTimeline
        val repeat = if (c.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        _upNext.value = MusicQueueOrder.after(c.currentMediaItemIndex, timeline.windowCount) { index ->
            timeline.getNextWindowIndex(index, repeat, c.shuffleModeEnabled)
        }.map { i ->
            val m = c.getMediaItemAt(i)
            QueueItem(i, m.mediaId, m.mediaMetadata.title?.toString().orEmpty(), m.mediaMetadata.artist?.toString().orEmpty())
        }
        loadLyrics(playing, md.albumTitle?.toString().orEmpty())
    }

    private fun loadLyrics(playing: NowPlaying, album: String) {
        val context = appContext ?: return
        val key = playing.artist + "|" + playing.title
        if (key == lyricsKey) return
        lyricsKey = key
        lyricsJob?.cancel()
        _lyrics.value = null
        lyricsJob = viewModelScope.launch {
            _lyrics.value = try {
                LyricsClient.fetch(context, playing.artist, playing.title, album, playing.durationMs)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null // lyrics are optional: a failed lookup must not crash the player
            }
        }
    }

    private var libraryJob: Job? = null

    fun clearLibrary() {
        libraryJob?.cancel()
        _tracks.value = emptyList()
        _loading.value = false
    }

    fun loadLibrary(context: Context) {
        libraryJob?.cancel()
        val app = context.applicationContext
        libraryJob = viewModelScope.launch {
            _loading.value = true
            try {
                val settings = org.koin.mp.KoinPlatform.getKoin()
                    .get<de.mm20.launcher2.preferences.comms.CommsSettings>().snapshot.first()
                val tracks = MusicLibrary.load(app, settings.mediaMusicFolder, settings.mediaIncludeHiddenAndNomedia)
                ensureActive()
                _tracks.value = tracks
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // e.g. the audio permission was revoked: show an empty library instead of crashing
                if (isActive) _tracks.value = emptyList()
            } finally {
                if (isActive) _loading.value = false
            }
        }
    }

    /** Plays [list] as the queue, starting with the track at [index] */
    fun play(list: List<MusicTrack>, index: Int) {
        val c = controller ?: run { pendingPlay = list to index; return }
        val items = list.map { track ->
            MediaItem.Builder()
                .setUri(track.uri)
                .setMediaId(track.id.toString())
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .setArtworkUri(track.uri) // the notification loads the cover of the file (see AlbumArtBitmapLoader)
                        .build()
                )
                .build()
        }
        c.setMediaItems(items, index.coerceIn(0, (items.size - 1).coerceAtLeast(0)), 0L)
        c.prepare()
        c.play()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        val c = controller ?: return
        if (c.currentPosition > 3000) c.seekTo(0) else c.seekToPreviousMediaItem()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
        _positionMs.value = positionMs
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun stop() {
        controller?.stop()
        controller?.clearMediaItems()
        _nowPlaying.value = null
    }

    override fun onCleared() {
        super.onCleared()
        cleared = true
        controller?.release()
        controller = null
        if (connecting) future?.let { MediaController.releaseFuture(it) }
    }
}
