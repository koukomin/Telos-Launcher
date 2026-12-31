package de.mm20.launcher2.ui.media.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class YouTubeQualityPreset(val label: String, val maxHeight: Int) {
    AUTO("Auto", 0),
    UHD_4K("2160p 4K", 2160),
    QHD_1440("1440p", 1440),
    FHD_1080("1080p", 1080),
    HD_720("720p", 720),
    SD_480("480p", 480),
    AUDIO_ONLY("Audio Only", -1),
}

enum class SponsorBlockCategory(val key: String, val label: String) {
    SPONSOR("sponsor", "Sponsor"),
    INTRO("intro", "Intro"),
    OUTRO("outro", "Outro"),
    SELF_PROMO("selfpromo", "Self-Promo"),
    INTERACTION("interaction", "Interaction"),
    MUSIC_OFFTOPIC("music_offtopic", "Non-Music"),
}

data class LocalYouTubeSubscription(
    val channelId: String,
    val name: String,
    val url: String,
)

data class YouTubePowerState(
    val hideShorts: Boolean = true,
    val hideLive: Boolean = false,
    val sponsorBlock: Boolean = true,
    val sponsorBlockCategories: Set<SponsorBlockCategory> = setOf(
        SponsorBlockCategory.SPONSOR,
        SponsorBlockCategory.INTRO,
        SponsorBlockCategory.OUTRO,
        SponsorBlockCategory.SELF_PROMO,
    ),
    val returnDislikes: Boolean = true,
    val audioOnlyMode: Boolean = false,
    val backgroundPlay: Boolean = true,
    val autoPip: Boolean = true,
    val cleanTitles: Boolean = false,
    val amoledMorpheTheme: Boolean = true,
    val defaultQuality: YouTubeQualityPreset = YouTubeQualityPreset.FHD_1080,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val sleepTimerMinutes: Int = 0,
)

/**
 * Unified NewTube / NewPipe / LibreTube / Morphe power-user preferences and helpers
 * for Telos YouTube:
 * - SponsorBlock categories & Return YouTube Dislike ratio formatting
 * - Hide Shorts & Hide Live streams, DeArrow / Clean Titles
 * - Background playback, Audio-Only mode, Auto PiP
 * - Quality presets (4K/1440p/1080p/720p/480p/Audio), Speed (0.25x-3.0x), Pitch, Sleep Timer
 * - Local account-free Subscriptions (with NewPipe JSON import/export)
 * - Morphe AMOLED dark UI theme toggle
 */
object YouTubePowerPreferences {
    private const val PREFS = "telos_youtube_power"
    private const val KEY_HIDE_SHORTS = "hide_shorts"
    private const val KEY_HIDE_LIVE = "hide_live"
    private const val KEY_SPONSOR_BLOCK = "sponsor_block"
    private const val KEY_RETURN_DISLIKES = "return_dislikes"
    private const val KEY_AUDIO_ONLY = "audio_only"
    private const val KEY_BACKGROUND_PLAY = "background_play"
    private const val KEY_AUTO_PIP = "auto_pip"
    private const val KEY_CLEAN_TITLES = "clean_titles"
    private const val KEY_AMOLED = "amoled_morphe_theme"
    private const val KEY_QUALITY = "default_quality"
    private const val KEY_SPEED = "playback_speed"
    private const val KEY_PITCH = "playback_pitch"
    private const val KEY_SLEEP_TIMER = "sleep_timer_min"
    private const val KEY_SUBSCRIPTIONS = "local_subscriptions_json"

    private val _state = MutableStateFlow(YouTubePowerState())
    val state: StateFlow<YouTubePowerState> = _state.asStateFlow()

    fun load(context: Context): YouTubePowerState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val qualityName = prefs.getString(KEY_QUALITY, YouTubeQualityPreset.FHD_1080.name)
        val quality = YouTubeQualityPreset.entries.firstOrNull { it.name == qualityName } ?: YouTubeQualityPreset.FHD_1080
        val loaded = YouTubePowerState(
            hideShorts = prefs.getBoolean(KEY_HIDE_SHORTS, true),
            hideLive = prefs.getBoolean(KEY_HIDE_LIVE, false),
            sponsorBlock = prefs.getBoolean(KEY_SPONSOR_BLOCK, true),
            returnDislikes = prefs.getBoolean(KEY_RETURN_DISLIKES, true),
            audioOnlyMode = prefs.getBoolean(KEY_AUDIO_ONLY, false),
            backgroundPlay = prefs.getBoolean(KEY_BACKGROUND_PLAY, true),
            autoPip = prefs.getBoolean(KEY_AUTO_PIP, true),
            cleanTitles = prefs.getBoolean(KEY_CLEAN_TITLES, false),
            amoledMorpheTheme = prefs.getBoolean(KEY_AMOLED, true),
            defaultQuality = quality,
            playbackSpeed = prefs.getFloat(KEY_SPEED, 1.0f).coerceIn(0.25f, 3.0f),
            playbackPitch = prefs.getFloat(KEY_PITCH, 1.0f).coerceIn(0.5f, 2.0f),
            sleepTimerMinutes = prefs.getInt(KEY_SLEEP_TIMER, 0).coerceAtLeast(0),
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

    fun setQuality(context: Context, preset: YouTubeQualityPreset) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_QUALITY, preset.name).apply()
        _state.value = _state.value.copy(defaultQuality = preset)
    }

    fun setPlaybackSpeed(context: Context, speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putFloat(KEY_SPEED, clamped).apply()
        _state.value = _state.value.copy(playbackSpeed = clamped)
    }

    fun setSleepTimerMinutes(context: Context, minutes: Int) {
        val clamped = minutes.coerceAtLeast(0)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_SLEEP_TIMER, clamped).apply()
        _state.value = _state.value.copy(sleepTimerMinutes = clamped)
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

    /** Formats Return YouTube Dislike like-to-dislike approval percentage (0..100%). */
    fun formatLikeRatio(likes: Long, dislikes: Long): Int {
        val total = likes.coerceAtLeast(0L) + dislikes.coerceAtLeast(0L)
        if (total <= 0L) return 100
        return ((likes.coerceAtLeast(0L) * 100L) / total).toInt().coerceIn(0, 100)
    }

    /** Exports local subscriptions in NewPipe-compatible JSON format. */
    fun exportSubscriptionsNewPipeJson(subs: List<LocalYouTubeSubscription>): String {
        val arr = JSONArray()
        subs.forEach { s ->
            arr.put(JSONObject().apply {
                put("service_id", 0)
                put("url", s.url)
                put("name", s.name)
            })
        }
        return JSONObject().apply {
            put("app_version", "Telos-YouTube")
            put("subscriptions", arr)
        }.toString(2)
    }

    /** Imports NewPipe-compatible JSON subscriptions. */
    fun importSubscriptionsNewPipeJson(json: String): List<LocalYouTubeSubscription> = runCatching {
        val root = JSONObject(json)
        val arr = root.optJSONArray("subscriptions") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                val name = obj.optString("name").trim()
                if (url.isNotEmpty() && name.isNotEmpty()) {
                    val id = url.substringAfterLast('/').ifBlank { name }
                    add(LocalYouTubeSubscription(channelId = id, name = name, url = url))
                }
            }
        }
    }.getOrDefault(emptyList())
}
