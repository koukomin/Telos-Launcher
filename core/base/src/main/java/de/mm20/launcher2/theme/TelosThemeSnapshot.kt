package de.mm20.launcher2.theme

import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.widget.TextView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Resolved Telos theme colours (ARGB) for hosts that cannot run Compose:
 * app widgets (RemoteViews), raw-View overlays, `android.app.AlertDialog`
 * activities in modules without a ui-common dependency, and notification
 * builders that need an accent synchronously.
 *
 * [de.mm20.launcher2.ui.theme.LauncherTheme] (feature/ui-common) writes the
 * snapshot whenever the resolved scheme changes; hosts read it with [read].
 * Before the first themed window has run (fresh install, widget placed
 * before the launcher ever opened) [read] falls back to the Calm Expressive
 * defaults for the system night mode, never to hardcoded white/black.
 */
data class TelosThemeColors(
    val dark: Boolean,
    val accent: Int,
    val onAccent: Int,
    val surface: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val surfaceContainerHigh: Int,
    val outline: Int,
)

object TelosThemeSnapshot {
    private const val PREFS = "telos_theme_snapshot"

    private val published = MutableStateFlow<TelosThemeColors?>(null)

    /** Latest resolved palette in this process; equal recompositions do not emit. */
    val updates = published.asStateFlow()

    // Calm Expressive defaults; keep in sync with calmLight()/calmDark() in
    // feature/ui-common TelosStyleColorSchemes.kt.
    private fun calmDefaults(dark: Boolean): TelosThemeColors = if (dark) {
        TelosThemeColors(
            dark = true,
            accent = 0xFF8FD3C6.toInt(), onAccent = 0xFF00332C.toInt(),
            surface = 0xFF101413.toInt(), onSurface = 0xFFDFE4E1.toInt(),
            onSurfaceVariant = 0xFFBEC9C4.toInt(),
            surfaceContainerHigh = 0xFF222927.toInt(), outline = 0xFF89938F.toInt(),
        )
    } else {
        TelosThemeColors(
            dark = false,
            accent = 0xFF0E5A52.toInt(), onAccent = 0xFFFFFFFF.toInt(),
            surface = 0xFFF7F8F7.toInt(), onSurface = 0xFF171C1A.toInt(),
            onSurfaceVariant = 0xFF3F4945.toInt(),
            surfaceContainerHigh = 0xFFE6EBE8.toInt(), outline = 0xFF6F7975.toInt(),
        )
    }

    fun read(context: Context): TelosThemeColors {
        val systemDark = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val defaults = calmDefaults(systemDark)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains("accent")) return defaults
        return TelosThemeColors(
            dark = prefs.getBoolean("dark", defaults.dark),
            accent = prefs.getInt("accent", defaults.accent),
            onAccent = prefs.getInt("onAccent", defaults.onAccent),
            surface = prefs.getInt("surface", defaults.surface),
            onSurface = prefs.getInt("onSurface", defaults.onSurface),
            onSurfaceVariant = prefs.getInt("onSurfaceVariant", defaults.onSurfaceVariant),
            surfaceContainerHigh = prefs.getInt("surfaceContainerHigh", defaults.surfaceContainerHigh),
            outline = prefs.getInt("outline", defaults.outline),
        )
    }

    /** No-op when unchanged, so themed windows can call this on every recomposition. */
    fun write(context: Context, colors: TelosThemeColors) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Persist the first resolution even when it happens to match the fallback:
        // other hosts may have a different Configuration until they are recreated.
        if (!prefs.contains("accent") || read(context) != colors) {
            prefs.edit()
                .putBoolean("dark", colors.dark)
                .putInt("accent", colors.accent)
                .putInt("onAccent", colors.onAccent)
                .putInt("surface", colors.surface)
                .putInt("onSurface", colors.onSurface)
                .putInt("onSurfaceVariant", colors.onSurfaceVariant)
                .putInt("surfaceContainerHigh", colors.surfaceContainerHigh)
                .putInt("outline", colors.outline)
                .apply()
        }
        // Publish even when the persisted palette already matched, so an existing
        // widget can reconcile on the first themed frame after process startup.
        published.value = colors
    }

    /** Platform dialog theme matching the snapshot's dark flag (for AlertDialog.Builder). */
    fun dialogThemeRes(context: Context): Int =
        if (read(context).dark) {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        }

    /**
     * Paint an already-shown platform [AlertDialog] with snapshot colours:
     * surface window, onSurface title/message, accent buttons. For modules
     * that cannot depend on ui-common/Compose.
     */
    fun applyToDialog(dialog: AlertDialog) {
        val colors = read(dialog.context)
        dialog.window?.setBackgroundDrawable(ColorDrawable(colors.surface))
        (dialog.findViewById(android.R.id.title) as? TextView)?.setTextColor(colors.onSurface)
        (dialog.findViewById(android.R.id.message) as? TextView)?.setTextColor(colors.onSurfaceVariant)
        for (which in intArrayOf(
            AlertDialog.BUTTON_POSITIVE,
            AlertDialog.BUTTON_NEGATIVE,
            AlertDialog.BUTTON_NEUTRAL,
        )) {
            dialog.getButton(which)?.setTextColor(colors.accent)
        }
    }
}
