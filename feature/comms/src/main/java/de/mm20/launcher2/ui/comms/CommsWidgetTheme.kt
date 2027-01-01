package de.mm20.launcher2.ui.comms

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import android.widget.RemoteViews
import de.mm20.launcher2.feature.comms.R
import de.mm20.launcher2.theme.TelosThemeColors
import de.mm20.launcher2.theme.TelosThemeSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull

/** Only the three colours actually used by the communications widgets. */
internal data class WidgetThemePalette(
    val surface: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
) {
    companion object {
        fun from(colors: TelosThemeColors) = WidgetThemePalette(
            colors.surface, colors.onSurface, colors.onSurfaceVariant,
        )
    }
}

internal fun Flow<TelosThemeColors?>.widgetPalettes(): Flow<WidgetThemePalette> =
    mapNotNull { it?.let { colors -> WidgetThemePalette.from(colors) } }.distinctUntilChanged()

/**
 * Refresh existing widgets on actual palette changes, from the application
 * process scope. No receiver broadcasts, call-log queries or content changes.
 * Full provider updates and the colour-only updates share a lock so a full
 * update cannot overwrite a newer palette after a partial update.
 */
object CommsWidgetTheme {
    private val updateLock = Any()

    suspend fun observe(context: Context) {
        val app = context.applicationContext
        TelosThemeSnapshot.updates.widgetPalettes().collect {
            synchronized(updateLock) {
                // A provider may have updated while this emission was pending;
                // read the latest persisted colours rather than replay old ones.
                val palette = WidgetThemePalette.from(TelosThemeSnapshot.read(app))
                val manager = try {
                    AppWidgetManager.getInstance(app)
                } catch (_: RuntimeException) {
                    Log.w("CommsWidgetTheme", "Widget service unavailable")
                    null
                } ?: return@synchronized
                refresh(app, manager, DirectCallWidgetProvider::class.java, R.layout.widget_direct_call) {
                    applyDirectCallPalette(palette)
                }
                refresh(app, manager, RecentsWidgetProvider::class.java, R.layout.widget_recents) {
                    applyRecentsPalette(palette)
                }
            }
        }
    }

    private fun refresh(
        context: Context,
        manager: AppWidgetManager,
        provider: Class<*>,
        layout: Int,
        applyPalette: RemoteViews.() -> Unit,
    ) {
        try {
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids.isEmpty()) return
            // Use the array overload: Android merges these property actions into
            // the cached full RemoteViews (API 17+). Before a widget has its first
            // full update, Android ignores this call; onUpdate builds with the
            // current palette, so content and PendingIntents are never replaced.
            manager.partiallyUpdateAppWidget(ids, RemoteViews(context.packageName, layout).apply(applyPalette))
        } catch (_: RuntimeException) {
            // Widget service may be unavailable while a host is being removed.
            // A palette refresh must not stop launcher startup or the observer.
            Log.w("CommsWidgetTheme", "Widget palette refresh unavailable")
        }
    }

    internal fun updateDirectCall(
        context: Context, manager: AppWidgetManager, id: Int, views: RemoteViews,
    ) = synchronized(updateLock) {
        views.applyDirectCallPalette(WidgetThemePalette.from(TelosThemeSnapshot.read(context)))
        manager.updateAppWidget(id, views)
    }

    internal fun updateRecents(
        context: Context, manager: AppWidgetManager, id: Int, views: RemoteViews,
    ) = synchronized(updateLock) {
        views.applyRecentsPalette(WidgetThemePalette.from(TelosThemeSnapshot.read(context)))
        manager.updateAppWidget(id, views)
    }

    private fun RemoteViews.applyDirectCallPalette(palette: WidgetThemePalette) {
        setInt(R.id.widget_direct_call_root, "setBackgroundColor", palette.surface)
        setTextColor(R.id.widget_direct_call_label, palette.onSurface)
    }

    private fun RemoteViews.applyRecentsPalette(palette: WidgetThemePalette) {
        setInt(R.id.widget_recents_root, "setBackgroundColor", palette.surface)
        setTextColor(R.id.widget_recents_title, palette.onSurface)
        setTextColor(R.id.widget_recents_body, palette.onSurfaceVariant)
    }
}
