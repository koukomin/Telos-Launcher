package de.mm20.launcher2.comms.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

internal data class CapturedMusicQueue(
    val items: List<MediaItem>, val currentIndex: Int,
    val position: Long, val shuffle: Boolean, val repeat: Int,
)

internal data class LoadedMusicQueue(val items: List<MediaItem>, val currentIndex: Int,
    val position: Long, val shuffle: Boolean, val repeat: Int)

/** One process-wide writer keeps old and new service instances ordered. */
internal object MusicQueueStore {
    private const val TAG = "MusicQueueStore"
    const val PREFS = "music_player_state"
    const val VERSION_KEY = "queueVersion"
    private const val FINGERPRINT_KEY = "queueFingerprint"
    private const val LEGACY_LIMIT = 1_000
    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "music-queue-store").apply { isDaemon = true } }
    private data class Pending(val context: Context, val captured: CapturedMusicQueue)
    private val writer = LatestMusicSnapshotWriter<Pending>(executor, { pending -> write(pending.context, pending.captured) }, {
        Log.w(TAG, "Unable to save music queue", it)
    })

    fun save(context: Context, captured: CapturedMusicQueue) {
        writer.submit(Pending(context.applicationContext, captured))
    }

    /** Run after writes submitted before this barrier have completed or failed. */
    fun afterWrites(onComplete: () -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        try { executor.execute { handler.post(onComplete) } }
        catch (e: RuntimeException) {
            Log.w(TAG, "Unable to schedule music queue barrier", e)
            handler.post(onComplete)
        }
    }

    fun load(context: Context, onLoaded: (LoadedMusicQueue?) -> Unit) {
        val app = context.applicationContext
        val handler = Handler(Looper.getMainLooper())
        try {
            executor.execute {
                val loaded = runCatching {
                    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    val hasGeneration = prefs.contains(VERSION_KEY)
                    val legacyVersion = prefs.getLong(VERSION_KEY, 0L).coerceAtLeast(0)
                    val full = runCatching { atomic(app).openRead().use(MusicQueueCodec::read) }.getOrNull()
                    val expected = prefs.getString(FINGERPRINT_KEY, null)
                    val changedByOlderVersion = expected != null && expected != fingerprint(prefs)
                    // A failed newer full write must not override the newer legacy fallback or a clear.
                    val legacy = if (!hasGeneration || changedByOlderVersion || full == null || full.version < legacyVersion) readLegacy(prefs, legacyVersion) else null
                    // Older releases clear all preference keys when the user stops and clears the queue.
                    val state = if (!hasGeneration || changedByOlderVersion) legacy else MusicQueueLegacy.newest(full, legacy, legacyVersion)
                    state?.let { saved ->
                        LoadedMusicQueue(saved.tracks.map { track ->
                            MediaItem.Builder().setUri(Uri.parse(track.uri)).setMediaId(track.id)
                                .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
                                    .setAlbumTitle(track.album).setArtworkUri(track.art.takeIf { it.isNotBlank() }?.let(Uri::parse))
                                    .build()).build()
                        }, saved.currentIndex, saved.position, saved.shuffle, saved.repeat)
                    }
                }.onFailure { Log.w(TAG, "Unable to load music queue", it) }.getOrNull()
                handler.post { onLoaded(loaded) }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to schedule music queue load", e)
            handler.post { onLoaded(null) }
        }
    }

    private fun atomic(context: Context) = AtomicFile(File(context.filesDir, "music_queue_v1.bin"))

    private fun write(context: Context, captured: CapturedMusicQueue) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val atomic = atomic(context)
        val fileVersion = runCatching { atomic.openRead().use(MusicQueueCodec::readVersion) }.getOrDefault(0L)
        val previousVersion = maxOf(fileVersion, prefs.getLong(VERSION_KEY, 0L).coerceAtLeast(0))
        check(previousVersion < Long.MAX_VALUE)
        val version = previousVersion + 1
        val legacy = if (captured.items.isEmpty()) null else
            MusicQueueSnapshotPlan.select(captured.items.size, captured.currentIndex, LEGACY_LIMIT) { index ->
                captured.items[index].takeIf { it.localConfiguration?.uri != null }
            } ?: error("Current music item has no saved URI")
        val editor = prefs.edit().clear().putLong(VERSION_KEY, version)
        if (legacy != null) {
            val array = JSONArray()
            legacy.items.forEach { item ->
                val md = item.mediaMetadata
                array.put(JSONObject().put("id", item.mediaId).put("uri", requireNotNull(item.localConfiguration?.uri).toString())
                    .put("title", md.title?.toString().orEmpty()).put("artist", md.artist?.toString().orEmpty())
                    .put("album", md.albumTitle?.toString().orEmpty()).put("art", md.artworkUri?.toString().orEmpty()))
            }
            val raw = array.toString()
            editor.putString("items", raw).putInt("index", legacy.currentIndex)
                .putLong("position", captured.position).putBoolean("shuffle", captured.shuffle).putInt("repeat", captured.repeat)
                .putString(FINGERPRINT_KEY, MusicQueueLegacy.fingerprint(raw, legacy.currentIndex, captured.position, captured.shuffle, captured.repeat))
        }
        if (!editor.commit()) Log.w(TAG, "Unable to save legacy music queue fallback")
        val state = if (captured.items.isEmpty()) {
            MusicQueueState(version, emptyList(), -1, 0, captured.shuffle, captured.repeat)
        } else {
            val selected = MusicQueueSnapshotPlan.select(captured.items.size, captured.currentIndex, captured.items.size) { index ->
                captured.items[index].takeIf { it.localConfiguration?.uri != null }
            } ?: error("Current music item has no saved URI")
            check(selected.items.size == captured.items.size) { "Music queue contains an item without a saved URI" }
            val tracks = selected.items.map { item ->
                val metadata = item.mediaMetadata
                MusicQueueTrack(item.mediaId, requireNotNull(item.localConfiguration?.uri).toString(),
                    metadata.title?.toString().orEmpty(), metadata.artist?.toString().orEmpty(),
                    metadata.albumTitle?.toString().orEmpty(), metadata.artworkUri?.toString().orEmpty())
            }
            MusicQueueState(version, tracks, selected.currentIndex, captured.position, captured.shuffle, captured.repeat)
        }
        val output = atomic.startWrite()
        try { MusicQueueCodec.write(output, state); atomic.finishWrite(output) }
        catch (e: Exception) { atomic.failWrite(output); throw e }
    }

    private fun readLegacy(prefs: android.content.SharedPreferences, version: Long): MusicQueueState? =
        MusicQueueLegacy.read(prefs.getString("items", null), version, prefs.getInt("index", 0),
            prefs.getLong("position", 0L), prefs.getBoolean("shuffle", false), prefs.getInt("repeat", 0))

    private fun fingerprint(prefs: android.content.SharedPreferences): String = MusicQueueLegacy.fingerprint(
        prefs.getString("items", null), prefs.getInt("index", 0), prefs.getLong("position", 0L),
        prefs.getBoolean("shuffle", false), prefs.getInt("repeat", 0))
}
