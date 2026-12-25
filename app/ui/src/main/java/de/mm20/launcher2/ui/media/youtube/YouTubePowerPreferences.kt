package de.mm20.launcher2.ui.media.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class YouTubePowerState(
    val hideShorts: Boolean = true,
    val sponsorBlock: Boolean = true,
    val audioOnlyMode: Boolean = false,
    val cleanTitles: Boolean = false,
)

/**
 * Local settings and pure helpers for YouTube Tab 2026 power-user features:
 * - Hide Shorts (filters <= 60s / #shorts / /shorts/ URLs)
 * - SponsorBlock toggle
 * - 1-tap Audio-Only background playback mode
 * - Clean Titles (normalizes ALL-CAPS clickbait titles)
 */
object YouTubePowerPreferences {
    private const val PREFS = "telos_youtube_power"
    private const val KEY_HIDE_SHORTS = "hide_shorts"
    private const val KEY_SPONSOR_BLOCK = "sponsor_block"
    private const val KEY_AUDIO_ONLY = "audio_only"
    private const val KEY_CLEAN_TITLES = "clean_titles"

    private val _state = MutableStateFlow(YouTubePowerState())
    val state: StateFlow<YouTubePowerState> = _state.asStateFlow()

    fun load(context: Context): YouTubePowerState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val loaded = YouTubePowerState(
            hideShorts = prefs.getBoolean(KEY_HIDE_SHORTS, true),
            sponsorBlock = prefs.getBoolean(KEY_SPONSOR_BLOCK, true),
            audioOnlyMode = prefs.getBoolean(KEY_AUDIO_ONLY, false),
            cleanTitles = prefs.getBoolean(KEY_CLEAN_TITLES, false),
        )
        _state.value = loaded
        return loaded
    }

    fun setHideShorts(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HIDE_SHORTS, enabled).apply()
        _state.value = _state.value.copy(hideShorts = enabled)
    }

    fun setSponsorBlock(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SPONSOR_BLOCK, enabled).apply()
        _state.value = _state.value.copy(sponsorBlock = enabled)
    }

    fun setAudioOnlyMode(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUDIO_ONLY, enabled).apply()
        _state.value = _state.value.copy(audioOnlyMode = enabled)
    }

    fun setCleanTitles(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CLEAN_TITLES, enabled).apply()
        _state.value = _state.value.copy(cleanTitles = enabled)
    }

    fun isShortVideo(url: String, title: String, durationSeconds: Long?): Boolean {
        if (url.contains("/shorts/", ignoreCase = true)) return true
        if (title.contains("#shorts", ignoreCase = true)) return true
        if (durationSeconds != null && durationSeconds in 1L..60L) return true
        return false
    }

    fun normalizeTitle(title: String): String {
        val letters = title.filter { it.isLetter() }
        if (letters.length < 8) return title
        val upperRatio = letters.count { it.isUpperCase() }.toFloat() / letters.length.toFloat()
        if (upperRatio < 0.72f) return title
        val lower = title.lowercase(Locale.getDefault())
        return lower.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }
}
