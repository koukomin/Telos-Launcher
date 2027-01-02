package de.mm20.launcher2.ui.help

import de.mm20.launcher2.preferences.IconShape
import de.mm20.launcher2.preferences.ui.theme.TelosAccentMode
import de.mm20.launcher2.preferences.ui.theme.TelosAccentSeed
import de.mm20.launcher2.preferences.ui.theme.TelosDarkVariant
import de.mm20.launcher2.preferences.ui.theme.TelosThemePrefs
import de.mm20.launcher2.preferences.ui.theme.TelosThemeStyle

/** Pure onboarding logic: step order, skip/resume, preset catalog. Unit-tested. */
internal enum class OnboardingStep(val id: String, val optional: Boolean) {
    Welcome("welcome", false),
    Preset("preset", false),
    Defaults("defaults", true),
    Permissions("permissions", true),
    Basics("basics", true),
    Accessibility("accessibility", true),
    Restore("restore", true),
    Finish("finish", false),
    ;

    companion object {
        fun fromIndex(index: Int): OnboardingStep = entries.getOrElse(index) { Welcome }
    }
}

internal object OnboardingLogic {
    const val NOT_STARTED = "not_started"
    const val IN_PROGRESS = "in_progress"
    const val SKIPPED = "skipped"
    const val COMPLETED = "completed"

    /** Show the wizard on first launch, and resume it if it was left in progress. */
    fun shouldShow(state: String, helpIntroShown: Boolean): Boolean =
        state == IN_PROGRESS || (state == NOT_STARTED && !helpIntroShown)

    /** Steps already satisfied on this device are skipped automatically. */
    fun visibleSteps(done: Set<String>): List<OnboardingStep> =
        OnboardingStep.entries.filter { it.id !in done || !it.optional }

    fun nextIndex(current: Int, done: Set<String>): Int {
        val steps = visibleSteps(done)
        return (current + 1).coerceAtMost(steps.lastIndex)
    }

    fun progress(current: Int, done: Set<String>): Float {
        val total = visibleSteps(done).size
        if (total <= 1) return 1f
        return (current.coerceIn(0, total - 1).toFloat() / (total - 1)).coerceIn(0f, 1f)
    }

    fun incomplete(skipped: List<String>, done: Set<String>): List<OnboardingStep> =
        OnboardingStep.entries.filter { it.optional && (it.id in skipped) && it.id !in done }

    fun encodeLook(prefs: TelosThemePrefs): String =
        listOf(prefs.style.name, prefs.accentMode.name, prefs.accentSeedArgb.toString(),
            prefs.darkVariant.name, prefs.glassEnabled.toString()).joinToString("|")

    fun decodeLook(encoded: String): TelosThemePrefs? {
        if (encoded.length > 256) return null
        val parts = encoded.split("|")
        if (parts.size != 5) return null
        return runCatching {
            TelosThemePrefs(
                style = TelosThemeStyle.valueOf(parts[0]),
                accentMode = TelosAccentMode.valueOf(parts[1]),
                accentSeedArgb = parts[2].toLong(),
                darkVariant = TelosDarkVariant.valueOf(parts[3]),
                glassEnabled = parts[4].toBooleanStrict(),
            )
        }.getOrNull()
    }
}

/** A curated look: theme + icons + grid/dock + generated gradient wallpaper. */
internal data class TelosPreset(
    val id: String,
    val nameRes: Int,
    val descRes: Int,
    val theme: TelosThemePrefs,
    val iconShape: IconShape,
    val gridColumns: Int,
    val iconSize: Int,
    val showLabels: Boolean,
    val dock: Boolean,
    val dockColumns: Int,
    /** Gradient wallpaper stops (ARGB), generated on device — no bundled images. */
    val wallpaperStops: List<Long>,
    val fontScale: Float = 1f,
)

internal object TelosPresets {
    val all: List<TelosPreset> = listOf(
        TelosPreset(
            id = "calm",
            nameRes = de.mm20.launcher2.i18n.R.string.onb_preset_calm,
            descRes = de.mm20.launcher2.i18n.R.string.onb_preset_calm_desc,
            theme = TelosThemePrefs(TelosThemeStyle.CalmExpressive, TelosAccentMode.Dynamic,
                TelosAccentSeed.TelosTeal.argb, TelosDarkVariant.Soft, glassEnabled = true),
            iconShape = IconShape.Squircle, gridColumns = 5, iconSize = 52, showLabels = true,
            dock = true, dockColumns = 5,
            wallpaperStops = listOf(0xFF0B2E35, 0xFF14666B, 0xFF7FB5A8),
        ),
        TelosPreset(
            id = "monochrome",
            nameRes = de.mm20.launcher2.i18n.R.string.onb_preset_mono,
            descRes = de.mm20.launcher2.i18n.R.string.onb_preset_mono_desc,
            theme = TelosThemePrefs(TelosThemeStyle.MonochromeInstrument, TelosAccentMode.Static,
                TelosAccentSeed.SignalOrange.argb, TelosDarkVariant.Oled, glassEnabled = false),
            iconShape = IconShape.Circle, gridColumns = 5, iconSize = 50, showLabels = true,
            dock = true, dockColumns = 5,
            wallpaperStops = listOf(0xFF000000, 0xFF141414, 0xFF2A2A2A),
        ),
        TelosPreset(
            id = "liquid",
            nameRes = de.mm20.launcher2.i18n.R.string.onb_preset_liquid,
            descRes = de.mm20.launcher2.i18n.R.string.onb_preset_liquid_desc,
            theme = TelosThemePrefs(TelosThemeStyle.LiquidTelos, TelosAccentMode.Dynamic,
                TelosAccentSeed.Ocean.argb, TelosDarkVariant.Soft, glassEnabled = true),
            iconShape = IconShape.Pebble, gridColumns = 4, iconSize = 58, showLabels = true,
            dock = true, dockColumns = 4,
            wallpaperStops = listOf(0xFF0A1E4A, 0xFF155E8A, 0xFF4FC3D9),
        ),
        TelosPreset(
            id = "minimal",
            nameRes = de.mm20.launcher2.i18n.R.string.onb_preset_minimal,
            descRes = de.mm20.launcher2.i18n.R.string.onb_preset_minimal_desc,
            theme = TelosThemePrefs(TelosThemeStyle.CalmExpressive, TelosAccentMode.Static,
                TelosAccentSeed.Graphite.argb, TelosDarkVariant.Soft, glassEnabled = false),
            iconShape = IconShape.Circle, gridColumns = 4, iconSize = 56, showLabels = false,
            dock = false, dockColumns = 4,
            wallpaperStops = listOf(0xFF1C1E22, 0xFF33373E, 0xFF565D68),
        ),
        TelosPreset(
            id = "productivity",
            nameRes = de.mm20.launcher2.i18n.R.string.onb_preset_productivity,
            descRes = de.mm20.launcher2.i18n.R.string.onb_preset_productivity_desc,
            theme = TelosThemePrefs(TelosThemeStyle.CalmExpressive, TelosAccentMode.Static,
                TelosAccentSeed.Violet.argb, TelosDarkVariant.Soft, glassEnabled = true),
            iconShape = IconShape.RoundedSquare, gridColumns = 6, iconSize = 46, showLabels = true,
            dock = true, dockColumns = 6,
            wallpaperStops = listOf(0xFF1D1440, 0xFF3D2A7A, 0xFF7A5FB5),
        ),
    )

    fun byId(id: String): TelosPreset? = all.firstOrNull { it.id == id }
}
