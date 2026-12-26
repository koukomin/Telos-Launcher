package de.mm20.launcher2.search

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TelosIconStyle(val key: String) {
    AUTO_DUAL("auto_dual"),
    VIBRANT_LIGHT("vibrant_light"),
    OBSIDIAN_DARK("obsidian_dark"),
    MONET_TINTED("monet_tinted"),
}

data class TelosIconPalette(
    val lightStartArgb: Int,
    val lightEndArgb: Int,
    val darkAccentArgb: Int,
)

data class TelosIconRenderColors(
    val backgroundStartArgb: Int,
    val backgroundEndArgb: Int,
    val foregroundTintArgb: Int,
    val borderStrokeArgb: Int,
    val isDarkPlate: Boolean,
)

/**
 * 2026 Neo-Adaptive Icon Theme Engine for Telos Virtual Apps and the Built-in Telos Icon Pack.
 * - Light Theme ("Vibrant Soft Gradient"): smooth 2-stop diagonal gradient + crisp white glyph
 * - Dark Theme ("Obsidian Neon-Tinted"): deep obsidian gradient tinted with 14% app hue + luminous neon/pastel glyph
 * - Monet Tinted: harmonizes tiles with the user's Material You wallpaper accent
 */
object TelosIconThemeEngine {
    private const val PREFS = "telos_icon_theme_2026"
    private const val KEY_STYLE = "icon_style"
    private const val KEY_UNIVERSAL_AUTO_THEME = "universal_auto_theme"

    private val _style = MutableStateFlow(TelosIconStyle.AUTO_DUAL)
    val style: StateFlow<TelosIconStyle> = _style.asStateFlow()

    private val _universalAutoTheme = MutableStateFlow(true)
    val universalAutoTheme: StateFlow<Boolean> = _universalAutoTheme.asStateFlow()

    fun getStyle(context: Context): TelosIconStyle {
        val key = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, TelosIconStyle.AUTO_DUAL.key)
        val resolved = TelosIconStyle.entries.firstOrNull { it.key == key } ?: TelosIconStyle.AUTO_DUAL
        _style.value = resolved
        return resolved
    }

    fun setStyle(context: Context, style: TelosIconStyle) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_STYLE, style.key).apply()
        _style.value = style
    }

    fun isUniversalAutoThemeEnabled(context: Context): Boolean {
        val enabled = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNIVERSAL_AUTO_THEME, true)
        _universalAutoTheme.value = enabled
        return enabled
    }

    fun setUniversalAutoThemeEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_UNIVERSAL_AUTO_THEME, enabled).apply()
        _universalAutoTheme.value = enabled
    }

    fun isSystemDarkMode(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    /** Curated 2026 category palettes for all 39 Telos virtual apps. */
    fun paletteForDomain(domain: String, fallbackSeedArgb: Int = 0xFF00B4D8.toInt()): TelosIconPalette = when (domain) {
        // Communication (Emerald / Teal / Sky)
        "telos_phone_app" -> TelosIconPalette(0xFF10B981.toInt(), 0xFF047857.toInt(), 0xFF34D399.toInt())
        "telos_messages_app" -> TelosIconPalette(0xFF0EA5E9.toInt(), 0xFF0369A1.toInt(), 0xFF38BDF8.toInt())
        "telos_contacts_app" -> TelosIconPalette(0xFF6366F1.toInt(), 0xFF4338CA.toInt(), 0xFF818CF8.toInt())
        "telos_ermis_app" -> TelosIconPalette(0xFF06B6D4.toInt(), 0xFF0E7490.toInt(), 0xFF22D3EE.toInt())

        // Media & Entertainment (Crimson / Coral / Violet / Magenta)
        "telos_media_app" -> TelosIconPalette(0xFFA855F7.toInt(), 0xFF6D28D9.toInt(), 0xFFC084FC.toInt())
        "telos_music_app" -> TelosIconPalette(0xFFEC4899.toInt(), 0xFFBE185D.toInt(), 0xFFF472B6.toInt())
        "telos_youtube_app" -> TelosIconPalette(0xFFEF4444.toInt(), 0xFFB91C1C.toInt(), 0xFFF87171.toInt())
        "telos_youtube_music_app" -> TelosIconPalette(0xFFF43F5E.toInt(), 0xFF9F1239.toInt(), 0xFFFB7185.toInt())
        "telos_video_app" -> TelosIconPalette(0xFF8B5CF6.toInt(), 0xFF5B21B6.toInt(), 0xFFA78BFA.toInt())
        "telos_tv_app" -> TelosIconPalette(0xFF3B82F6.toInt(), 0xFF1D4ED8.toInt(), 0xFF60A5FA.toInt())
        "telos_stremio_app" -> TelosIconPalette(0xFF7C3AED.toInt(), 0xFF4C1D95.toInt(), 0xFFA78BFA.toInt())
        "telos_radio_app" -> TelosIconPalette(0xFFF97316.toInt(), 0xFFC2410C.toInt(), 0xFFFB923C.toInt())
        "telos_akou_app" -> TelosIconPalette(0xFF0284C7.toInt(), 0xFF0369A1.toInt(), 0xFF38BDF8.toInt())
        "telos_games_app" -> TelosIconPalette(0xFF14B8A6.toInt(), 0xFF0F766E.toInt(), 0xFF2DD4BF.toInt())

        // Camera & Imaging (Sunset / Rose / Purple)
        "telos_camera_app" -> TelosIconPalette(0xFFFB7185.toInt(), 0xFFE11D48.toInt(), 0xFFFDA4AF.toInt())
        "telos_photos_app" -> TelosIconPalette(0xFFF59E0B.toInt(), 0xFFD97706.toInt(), 0xFFFBBF24.toInt())
        "telos_viewer_app" -> TelosIconPalette(0xFF10B981.toInt(), 0xFF047857.toInt(), 0xFF34D399.toInt())
        "telos_screenshot_app" -> TelosIconPalette(0xFFD946EF.toInt(), 0xFFA21CAF.toInt(), 0xFFE879F9.toInt())
        "telos_screen_recorder_app" -> TelosIconPalette(0xFFF43F5E.toInt(), 0xFFBE123C.toInt(), 0xFFFB7185.toInt())
        "telos_voice_recorder_app" -> TelosIconPalette(0xFFEF4444.toInt(), 0xFFDC2626.toInt(), 0xFFFCA5A5.toInt())

        // Utilities & Productivity (Amber / Cobalt / Indigo)
        "telos_weather_app" -> TelosIconPalette(0xFF38BDF8.toInt(), 0xFF0284C7.toInt(), 0xFF7DD3FC.toInt())
        "telos_files_app" -> TelosIconPalette(0xFF14B8A6.toInt(), 0xFF0F766E.toInt(), 0xFF5EEAD4.toInt())
        "telos_downloads_app" -> TelosIconPalette(0xFF06B6D4.toInt(), 0xFF0891B2.toInt(), 0xFF67E8F9.toInt())
        "telos_calculator_app" -> TelosIconPalette(0xFF8B5CF6.toInt(), 0xFF6D28D9.toInt(), 0xFFC4B5FD.toInt())
        "telos_notes_app" -> TelosIconPalette(0xFFF59E0B.toInt(), 0xFFB45309.toInt(), 0xFFFCD34D.toInt())
        "telos_calendar_app" -> TelosIconPalette(0xFF3B82F6.toInt(), 0xFF1E40AF.toInt(), 0xFF93C5FD.toInt())
        "telos_clock_app" -> TelosIconPalette(0xFF6366F1.toInt(), 0xFF3730A3.toInt(), 0xFFA5B4FC.toInt())
        "telos_flashlight_app" -> TelosIconPalette(0xFFEAB308.toInt(), 0xFFCA8A04.toInt(), 0xFFFDE047.toInt())
        "telos_magnifier_app" -> TelosIconPalette(0xFF0EA5E9.toInt(), 0xFF0369A1.toInt(), 0xFF7DD3FC.toInt())
        "telos_keyboard_app" -> TelosIconPalette(0xFF4F46E5.toInt(), 0xFF312E81.toInt(), 0xFF818CF8.toInt())
        "telos_fit_app" -> TelosIconPalette(0xFF22C55E.toInt(), 0xFF15803D.toInt(), 0xFF4ADE80.toInt())

        // System & Security (Cyan / Slate / Emerald / Rose)
        "telos_system_app" -> TelosIconPalette(0xFF0EA5E9.toInt(), 0xFF1E3A8A.toInt(), 0xFF38BDF8.toInt())
        "telos_apps_app" -> TelosIconPalette(0xFF6366F1.toInt(), 0xFF4338CA.toInt(), 0xFFA5B4FC.toInt())
        "telos_store_app" -> TelosIconPalette(0xFFEC4899.toInt(), 0xFF9D174D.toInt(), 0xFFF472B6.toInt())
        "telos_network_app" -> TelosIconPalette(0xFF00B4D8.toInt(), 0xFF0077B6.toInt(), 0xFF00F5D4.toInt())
        "telos_keepass_app" -> TelosIconPalette(0xFF10B981.toInt(), 0xFF065F46.toInt(), 0xFF34D399.toInt())
        "telos_sync_app" -> TelosIconPalette(0xFF6366F1.toInt(), 0xFF3730A3.toInt(), 0xFF818CF8.toInt())
        "telos_backup_app" -> TelosIconPalette(0xFF3B82F6.toInt(), 0xFF1D4ED8.toInt(), 0xFF60A5FA.toInt())
        "telos_trash_app" -> TelosIconPalette(0xFF64748B.toInt(), 0xFF334155.toInt(), 0xFF94A3B8.toInt())

        else -> paletteFromSeed(fallbackSeedArgb)
    }

    /** Pure-Kotlin ARGB linear interpolation (safe in JVM unit tests and Android runtime). */
    internal fun blendArgb(color1: Int, color2: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val inv = 1f - r
        val a = (((color1 ushr 24) and 0xFF) * inv + ((color2 ushr 24) and 0xFF) * r).toInt()
        val red = (((color1 ushr 16) and 0xFF) * inv + ((color2 ushr 16) and 0xFF) * r).toInt()
        val green = (((color1 ushr 8) and 0xFF) * inv + ((color2 ushr 8) and 0xFF) * r).toInt()
        val blue = ((color1 and 0xFF) * inv + (color2 and 0xFF) * r).toInt()
        return (a shl 24) or (red shl 16) or (green shl 8) or blue
    }

    internal fun withAlpha(color: Int, alpha: Int): Int =
        ((alpha.coerceIn(0, 255) shl 24) or (color and 0x00FFFFFF))

    /** Derives a smooth 2-stop Light + Obsidian Dark palette from any arbitrary seed ARGB color. */
    fun paletteFromSeed(seedArgb: Int): TelosIconPalette {
        val opaque = seedArgb or (0xFF shl 24)
        val end = blendArgb(opaque, 0xFF0F172A.toInt(), 0.28f)
        val darkAccent = blendArgb(opaque, 0xFFFFFFFF.toInt(), 0.32f)
        return TelosIconPalette(
            lightStartArgb = opaque,
            lightEndArgb = end,
            darkAccentArgb = darkAccent,
        )
    }

    fun resolveColors(
        palette: TelosIconPalette,
        style: TelosIconStyle,
        isSystemDark: Boolean,
        monetSeedArgb: Int = 0xFF38BDF8.toInt(),
    ): TelosIconRenderColors {
        val useDark = when (style) {
            TelosIconStyle.AUTO_DUAL -> isSystemDark
            TelosIconStyle.OBSIDIAN_DARK -> true
            TelosIconStyle.VIBRANT_LIGHT -> false
            TelosIconStyle.MONET_TINTED -> isSystemDark
        }
        val activePalette = if (style == TelosIconStyle.MONET_TINTED) paletteFromSeed(monetSeedArgb) else palette

        return if (useDark) {
            val obsidianBaseStart = 0xFF1A1D26.toInt()
            val obsidianBaseEnd = 0xFF0E1016.toInt()
            val bgStart = blendArgb(obsidianBaseStart, activePalette.darkAccentArgb, 0.14f)
            val bgEnd = blendArgb(obsidianBaseEnd, activePalette.lightEndArgb, 0.08f)
            val border = withAlpha(activePalette.darkAccentArgb, 64)
            TelosIconRenderColors(
                backgroundStartArgb = bgStart,
                backgroundEndArgb = bgEnd,
                foregroundTintArgb = activePalette.darkAccentArgb,
                borderStrokeArgb = border,
                isDarkPlate = true,
            )
        } else {
            TelosIconRenderColors(
                backgroundStartArgb = activePalette.lightStartArgb,
                backgroundEndArgb = activePalette.lightEndArgb,
                foregroundTintArgb = 0xFFFFFFFF.toInt(),
                borderStrokeArgb = 0x47FFFFFF,
                isDarkPlate = false,
            )
        }
    }

    fun createBackgroundDrawable(colors: TelosIconRenderColors): Drawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(colors.backgroundStartArgb, colors.backgroundEndArgb),
        ).apply {
            shape = GradientDrawable.RECTANGLE
        }

    fun tintForegroundDrawable(drawable: Drawable, colors: TelosIconRenderColors): Drawable {
        val wrapped = DrawableCompat.wrap(drawable.mutate())
        DrawableCompat.setTint(wrapped, colors.foregroundTintArgb)
        return wrapped
    }
}
