package de.mm20.launcher2.ui.media.stremio

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class StremioThemeAccent(val id: String, val label: String, val color: Color) {
    StremioViolet("violet", "Stremio Violet", Color(0xFF7B5BF5)),
    TelosCyan("cyan", "Telos Cyan", Color(0xFF00E5FF)),
    CinemaGold("gold", "Cinema Gold", Color(0xFFFFB300)),
    Crimson("crimson", "Crimson", Color(0xFFFF3B5C)),
    Emerald("emerald", "Emerald", Color(0xFF00E676)),
}

data class StremioPlusState(
    val autoSubtitleSync: Boolean = true,
    val skipIntroEnabled: Boolean = true,
    val themeAccent: StremioThemeAccent = StremioThemeAccent.StremioViolet,
)

/**
 * Local settings store for Stremio Plus features:
 * - Auto subtitle sync
 * - Skip intro
 * - Accent themes
 * - Up to 6 user profiles (managed via StremioProfiles)
 * - Pre-cache / offline buffer
 */
object StremioPlusPreferences {
    private const val PREFS = "telos_stremio_plus"
    private const val KEY_AUTO_SUB_SYNC = "auto_sub_sync"
    private const val KEY_SKIP_INTRO = "skip_intro"
    private const val KEY_ACCENT = "theme_accent"

    const val MAX_PROFILES = 6

    private val _state = MutableStateFlow(StremioPlusState())
    val state: StateFlow<StremioPlusState> = _state.asStateFlow()

    fun load(context: Context): StremioPlusState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val accentId = prefs.getString(KEY_ACCENT, StremioThemeAccent.StremioViolet.id)
        val accent = StremioThemeAccent.entries.firstOrNull { it.id == accentId } ?: StremioThemeAccent.StremioViolet
        val loaded = StremioPlusState(
            autoSubtitleSync = prefs.getBoolean(KEY_AUTO_SUB_SYNC, true),
            skipIntroEnabled = prefs.getBoolean(KEY_SKIP_INTRO, true),
            themeAccent = accent,
        )
        _state.value = loaded
        return loaded
    }

    fun setAutoSubtitleSync(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_SUB_SYNC, enabled).apply()
        _state.value = _state.value.copy(autoSubtitleSync = enabled)
    }

    fun setSkipIntro(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SKIP_INTRO, enabled).apply()
        _state.value = _state.value.copy(skipIntroEnabled = enabled)
    }

    fun setThemeAccent(context: Context, accent: StremioThemeAccent) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACCENT, accent.id).apply()
        _state.value = _state.value.copy(themeAccent = accent)
    }
}
