package de.mm20.launcher2.ui.media.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MetrolistAudioQuality(val label: String) {
    AUTO("Auto"),
    HIGH("High (Opus)"),
    MEDIUM("Medium"),
    LOW("Low (Data Saver)"),
}

enum class MetrolistContentFilter(val label: String) {
    ALL("All"),
    SFW_ONLY("SFW Only"),
    EXPLICIT_ONLY("Explicit Only"),
}

data class SyncedLyricLine(
    val timestampMs: Long,
    val text: String,
)

data class MetrolistState(
    val audioQuality: MetrolistAudioQuality = MetrolistAudioQuality.HIGH,
    val normalizeAudio: Boolean = true,
    val skipSilence: Boolean = false,
    val showSyncedLyrics: Boolean = true,
    val romanizeLyrics: Boolean = false,
    val hideAiGenerated: Boolean = false,
    val contentFilter: MetrolistContentFilter = MetrolistContentFilter.ALL,
    val scrobbleLastFm: Boolean = false,
    val scrobbleListenBrainz: Boolean = false,
    val dynamicArtworkTheme: Boolean = true,
    val sleepTimerMinutes: Int = 0,
)

/**
 * Metrolist-inspired power features for Telos YT Music:
 * - Material 3 Expressive dynamic artwork theme & audio quality presets
 * - Audio normalization, skip silence, and sleep timer
 * - Synced LRC lyrics parser & active-line lookup
 * - Spotify / Apple Music URL -> YouTube Music search query resolver
 * - Content filters (SFW/Explicit, Hide AI-generated)
 * - Scrobbling toggles (Last.fm / ListenBrainz)
 */
object MetrolistMusicTools {
    private const val PREFS = "telos_metrolist_ytmusic"
    private const val KEY_QUALITY = "audio_quality"
    private const val KEY_NORMALIZE = "normalize_audio"
    private const val KEY_SKIP_SILENCE = "skip_silence"
    private const val KEY_LYRICS = "show_synced_lyrics"
    private const val KEY_ROMANIZE = "romanize_lyrics"
    private const val KEY_HIDE_AI = "hide_ai_generated"
    private const val KEY_DYNAMIC_THEME = "dynamic_artwork_theme"
    private const val KEY_SLEEP_TIMER = "sleep_timer_min"

    private val _state = MutableStateFlow(MetrolistState())
    val state: StateFlow<MetrolistState> = _state.asStateFlow()

    fun load(context: Context): MetrolistState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val qName = prefs.getString(KEY_QUALITY, MetrolistAudioQuality.HIGH.name)
        val quality = MetrolistAudioQuality.entries.firstOrNull { it.name == qName } ?: MetrolistAudioQuality.HIGH
        val loaded = MetrolistState(
            audioQuality = quality,
            normalizeAudio = prefs.getBoolean(KEY_NORMALIZE, true),
            skipSilence = prefs.getBoolean(KEY_SKIP_SILENCE, false),
            showSyncedLyrics = prefs.getBoolean(KEY_LYRICS, true),
            romanizeLyrics = prefs.getBoolean(KEY_ROMANIZE, false),
            hideAiGenerated = prefs.getBoolean(KEY_HIDE_AI, false),
            dynamicArtworkTheme = prefs.getBoolean(KEY_DYNAMIC_THEME, true),
            sleepTimerMinutes = prefs.getInt(KEY_SLEEP_TIMER, 0).coerceAtLeast(0),
        )
        _state.value = loaded
        return loaded
    }

    fun setSkipSilence(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SKIP_SILENCE, enabled).apply()
        _state.value = _state.value.copy(skipSilence = enabled)
    }

    fun setNormalizeAudio(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_NORMALIZE, enabled).apply()
        _state.value = _state.value.copy(normalizeAudio = enabled)
    }

    private val LRC_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")

    /** Parses standard LRC synced lyrics into timestamped lines sorted by time. */
    fun parseLrcLyrics(lrc: String): List<SyncedLyricLine> =
        lrc.lineSequence()
            .mapNotNull { line ->
                val match = LRC_REGEX.find(line.trim()) ?: return@mapNotNull null
                val min = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val sec = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                val fracRaw = match.groupValues[3]
                val ms = when (fracRaw.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                val text = match.groupValues[4].trim()
                if (text.isEmpty()) null else SyncedLyricLine((min * 60_000L) + (sec * 1_000L) + ms, text)
            }
            .sortedBy { it.timestampMs }
            .toList()

    /** Finds the index of the active lyric line for a given playback position. */
    fun activeLyricIndex(lines: List<SyncedLyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timestampMs <= positionMs) idx = i else break
        }
        return idx
    }

    /** Detects Spotify or Apple Music share URLs so Telos YT Music can resolve them via search. */
    fun isExternalMusicServiceUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("open.spotify.com/") || lower.contains("music.apple.com/")
    }
}
