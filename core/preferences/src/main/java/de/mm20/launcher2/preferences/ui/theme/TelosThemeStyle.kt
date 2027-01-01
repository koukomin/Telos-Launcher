package de.mm20.launcher2.preferences.ui.theme

import kotlinx.serialization.Serializable

/**
 * User-selectable Telos visual styles (theme engine core).
 *
 * [CalmExpressive] is the default for new installs. [LegacyNeon] keeps the pre-redesign
 * look alive: when it is selected, `LauncherTheme` takes the exact legacy path
 * (ThemeRepository colors/shapes/typography/transparencies + cyber border effect),
 * so existing custom `.kvtheme` themes keep working untouched.
 *
 * Persisted by [name] inside [TelosThemePrefs]; never rename entries, only append.
 */
enum class TelosThemeStyle {
    CalmExpressive,
    MonochromeInstrument,
    LiquidTelos,
    LegacyNeon,
    ;

    /** Accent behaviour applied when the user picks this style in Settings. */
    val defaultAccentMode: TelosAccentMode
        get() = when (this) {
            CalmExpressive, LiquidTelos -> TelosAccentMode.Dynamic
            MonochromeInstrument, LegacyNeon -> TelosAccentMode.Static
        }

    /** Static seed (ARGB) used when accent mode is [TelosAccentMode.Static]. */
    val defaultAccentSeedArgb: Long
        get() = when (this) {
            CalmExpressive -> TelosAccentSeed.TelosTeal.argb
            MonochromeInstrument -> TelosAccentSeed.SignalOrange.argb
            LiquidTelos -> TelosAccentSeed.Ocean.argb
            LegacyNeon -> TelosAccentSeed.NeonCyan.argb
        }

    companion object {
        fun fromName(name: String?): TelosThemeStyle =
            entries.firstOrNull { it.name == name } ?: CalmExpressive
    }
}

/** Where the accent (primary/secondary/tertiary family) comes from. */
enum class TelosAccentMode {
    /** Wallpaper / system dynamic color (API 31+), static seed as fallback below that. */
    Dynamic,

    /** Fixed seed color chosen by the user (see [TelosAccentSeed] presets + custom ARGB). */
    Static,
}

/** How dark surfaces render when a dark scheme is active. Does not force dark by itself. */
enum class TelosDarkVariant {
    /** Soft dark: tinted near-black surfaces (default, better elevation readability). */
    Soft,

    /** OLED: true-black surface/background/containers, accents unchanged. */
    Oled,
}

/** Curated static accent seeds. Custom colors are stored as raw ARGB in [TelosThemePrefs]. */
enum class TelosAccentSeed(val argb: Long) {
    TelosTeal(0xFF0E5A52),
    SignalOrange(0xFFFF5C00),
    Ocean(0xFF256B84),
    Violet(0xFF6750A4),
    Rose(0xFFA63A5C),
    Forest(0xFF2E7D4F),
    Graphite(0xFF3A3A3A),
    NeonCyan(0xFF00F0FF),
}

/**
 * Persisted theme-engine preferences. One small JSON document in its own typed
 * DataStore (see [TelosThemeSettings]); deliberately independent from the legacy
 * theme ids in UiSettings so switching style never destroys a custom theme setup.
 *
 * NOTE (migration): defaults make [TelosThemeStyle.CalmExpressive] active on first
 * read, including for existing users upgrading. If the rollout should be opt-in,
 * change [style] default to LegacyNeon here — that single line is the switch.
 */
@Serializable
data class TelosThemePrefs(
    val style: TelosThemeStyle = TelosThemeStyle.CalmExpressive,
    val accentMode: TelosAccentMode = TelosAccentMode.Dynamic,
    val accentSeedArgb: Long = TelosAccentSeed.TelosTeal.argb,
    val darkVariant: TelosDarkVariant = TelosDarkVariant.Soft,
    /** Master glass switch; per-style glass tokens still decide where glass may appear. */
    val glassEnabled: Boolean = true,
) {
    /** Prefs as they should apply after a style switch (accent follows the style default). */
    fun withStyle(newStyle: TelosThemeStyle): TelosThemePrefs = copy(
        style = newStyle,
        accentMode = newStyle.defaultAccentMode,
        accentSeedArgb = newStyle.defaultAccentSeedArgb,
    )
}
