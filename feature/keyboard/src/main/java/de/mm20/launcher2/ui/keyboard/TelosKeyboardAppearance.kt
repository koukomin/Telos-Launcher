package de.mm20.launcher2.ui.keyboard

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt

/**
 * User-tunable IME look and behaviour. SharedPreferences so the IME and
 * settings stay in sync.
 *
 * Existing keys ("theme", "accent", "scale", "key_height", "key_font",
 * "key_borders", "number_row", "symbol_hints") keep their names, types and
 * defaults. Keys added for Gboard parity default to the previous behaviour:
 * dynamic colour on, glide/suggestions/haptics on, key sound off,
 * autocorrect off until it has been device-tested.
 */
object TelosKeyboardAppearance {
    const val PREFS = "telos_keyboard"
    const val DEFAULT_ACCENT = 0xFF00F0FFL
    val accentSwatches = longArrayOf(
        0xFF00F0FFL, 0xFF00E676L, 0xFFFF007FL, 0xFFFF9100L,
        0xFFFFFFFFL, 0xFF82B1FFL, 0xFFFF5252L, 0xFFD500F9L,
    )

    // Single source of truth for slider ranges and load-time clamping.
    const val SCALE_MIN = 0.75f
    const val SCALE_MAX = 1.4f
    const val KEY_HEIGHT_MIN = 38f
    const val KEY_HEIGHT_MAX = 76f
    const val KEY_FONT_MIN = 12f
    const val KEY_FONT_MAX = 28f
    const val DEFAULT_SCALE = 1f
    const val DEFAULT_KEY_HEIGHT = 52f
    const val DEFAULT_KEY_FONT = 18f

    internal var theme by mutableStateOf(KeyboardTheme.System)
    var accentArgb by mutableLongStateOf(DEFAULT_ACCENT)
    var keyboardScale by mutableFloatStateOf(DEFAULT_SCALE)
    var keyHeightDp by mutableFloatStateOf(DEFAULT_KEY_HEIGHT)
    var keyFontSp by mutableFloatStateOf(DEFAULT_KEY_FONT)
    var showKeyBorders by mutableStateOf(false)
    var showNumberRow by mutableStateOf(false)
    var showSymbolHints by mutableStateOf(true)

    /** Wallpaper-based Material colours (Android 12+); off = accent-seeded. */
    var dynamicColor by mutableStateOf(true)

    /** Side the keyboard docks to by default; the toolbar can still override. */
    var oneHandedSide by mutableStateOf(OneHandedSide.Off)

    var hapticsEnabled by mutableStateOf(true)
    /** 0f..1f, mapped by [hapticDurationMs] / [hapticAmplitude]. */
    var hapticStrength by mutableFloatStateOf(0.5f)
    var keySoundEnabled by mutableStateOf(false)
    /** 0f..1f, passed to AudioManager.playSoundEffect as its volume. */
    var keySoundVolume by mutableFloatStateOf(0.5f)

    var glideEnabled by mutableStateOf(true)
    /** The fading trail drawn while gliding (Gboard's glide indicator). */
    var glideTrailEnabled by mutableStateOf(true)
    var suggestionsEnabled by mutableStateOf(true)
    var autocorrectEnabled by mutableStateOf(false)
    /** Floating key pop-up preview while typing. */
    var keyPreviewEnabled by mutableStateOf(true)

    val accent: Color get() = Color(accentArgb.toInt())

    fun scaledKeyHeightDp(): Float = (keyHeightDp * keyboardScale).coerceIn(38f, 84f)
    fun scaledFontSp(): Float = (keyFontSp * keyboardScale).coerceIn(12f, 28f)

    /** 0 when haptics are off, otherwise 5..30 ms. */
    fun hapticDurationMs(): Long =
        if (!hapticsEnabled) 0L else (5f + hapticStrength.coerceIn(0f, 1f) * 25f).roundToInt().toLong()

    /** 0 when haptics are off, otherwise 40..255 for VibrationEffect amplitude. */
    fun hapticAmplitude(): Int =
        if (!hapticsEnabled) 0 else (40f + hapticStrength.coerceIn(0f, 1f) * 215f).roundToInt().coerceIn(1, 255)

    /** Null when key sound is off, otherwise the 0f..1f effect volume. */
    fun keySoundVolumeOrNull(): Float? =
        if (keySoundEnabled) keySoundVolume.coerceIn(0f, 1f) else null

    fun suggestionsVisible(privateMode: Boolean): Boolean = suggestionsEnabled && !privateMode

    /** Back to the shipped look; behaviour preferences are left untouched. */
    fun resetAppearance() {
        theme = KeyboardTheme.System
        accentArgb = DEFAULT_ACCENT
        keyboardScale = DEFAULT_SCALE
        keyHeightDp = DEFAULT_KEY_HEIGHT
        keyFontSp = DEFAULT_KEY_FONT
        showKeyBorders = false
        showNumberRow = false
        showSymbolHints = true
        dynamicColor = true
    }

    /**
     * @param applyOneHandedDefault pass true from the IME service so a fresh
     * process starts docked as configured; settings must not use it, or merely
     * opening settings would undo a toolbar one-handed toggle.
     */
    fun load(context: Context, applyOneHandedDefault: Boolean = false) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        theme = KeyboardTheme.fromPreference(p.getString("theme", null))
        accentArgb = p.getLong("accent", DEFAULT_ACCENT)
        keyboardScale = p.getFloat("scale", DEFAULT_SCALE).coerceIn(SCALE_MIN, SCALE_MAX)
        keyHeightDp = p.getFloat("key_height", DEFAULT_KEY_HEIGHT).coerceIn(KEY_HEIGHT_MIN, KEY_HEIGHT_MAX)
        keyFontSp = p.getFloat("key_font", DEFAULT_KEY_FONT).coerceIn(KEY_FONT_MIN, KEY_FONT_MAX)
        showKeyBorders = p.getBoolean("key_borders", false)
        showNumberRow = p.getBoolean("number_row", false)
        showSymbolHints = p.getBoolean("symbol_hints", true)
        dynamicColor = p.getBoolean("dynamic_color", true)
        oneHandedSide = when (p.getString("one_handed_side", null)) {
            "left" -> OneHandedSide.Left
            "right" -> OneHandedSide.Right
            else -> OneHandedSide.Off
        }
        if (applyOneHandedDefault) TelosKeyboardState.oneHandedSide = oneHandedSide
        hapticsEnabled = p.getBoolean("haptics_enabled", true)
        hapticStrength = p.getFloat("haptic_strength", 0.5f).coerceIn(0f, 1f)
        keySoundEnabled = p.getBoolean("key_sound_enabled", false)
        keySoundVolume = p.getFloat("key_sound_volume", 0.5f).coerceIn(0f, 1f)
        glideEnabled = p.getBoolean("glide_enabled", true)
        glideTrailEnabled = p.getBoolean("glide_trail_enabled", true)
        suggestionsEnabled = p.getBoolean("suggestions_enabled", true)
        autocorrectEnabled = p.getBoolean("autocorrect_enabled", false)
        keyPreviewEnabled = p.getBoolean("key_preview_enabled", true)
    }

    fun save(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("theme", theme.preferenceValue)
            .putLong("accent", accentArgb)
            .putFloat("scale", keyboardScale)
            .putFloat("key_height", keyHeightDp)
            .putFloat("key_font", keyFontSp)
            .putBoolean("key_borders", showKeyBorders)
            .putBoolean("number_row", showNumberRow)
            .putBoolean("symbol_hints", showSymbolHints)
            .putBoolean("dynamic_color", dynamicColor)
            .putString(
                "one_handed_side",
                when (oneHandedSide) {
                    OneHandedSide.Left -> "left"
                    OneHandedSide.Right -> "right"
                    OneHandedSide.Off -> "off"
                },
            )
            .putBoolean("haptics_enabled", hapticsEnabled)
            .putFloat("haptic_strength", hapticStrength)
            .putBoolean("key_sound_enabled", keySoundEnabled)
            .putFloat("key_sound_volume", keySoundVolume)
            .putBoolean("glide_enabled", glideEnabled)
            .putBoolean("glide_trail_enabled", glideTrailEnabled)
            .putBoolean("suggestions_enabled", suggestionsEnabled)
            .putBoolean("autocorrect_enabled", autocorrectEnabled)
            .putBoolean("key_preview_enabled", keyPreviewEnabled)
            .apply()
    }
}
