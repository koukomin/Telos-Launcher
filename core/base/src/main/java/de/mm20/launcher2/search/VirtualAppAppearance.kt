package de.mm20.launcher2.search

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.app.NotificationCompat
import de.mm20.launcher2.theme.TelosThemeSnapshot

/**
 * Recents and notifications of built-in apps must show that app's icon, not the Telos launcher icon.
 * Recents only reliably picks up a [Bitmap] [ActivityManager.TaskDescription]; a resource id is
 * ignored or crashes on older APIs and with vector drawables.
 */
object VirtualAppAppearance {

    @DrawableRes
    fun glyph(domain: String): Int? = TelosAppIcons.foreground(domain) ?: TelosAppIcons.forDomain(domain)

    fun bitmap(context: Context, @DrawableRes res: Int, sizePx: Int = 192): Bitmap? {
        val d = AppCompatResources.getDrawable(context, res) ?: return null
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        d.setBounds(0, 0, sizePx, sizePx)
        d.draw(canvas)
        return bmp
    }

    fun largeIcon(context: Context, domain: String): Bitmap? {
        val res = TelosAppIcons.forDomain(domain) ?: return null
        val px = (48f * context.resources.displayMetrics.density).toInt().coerceIn(96, 256)
        return bitmap(context, res, px)
    }

    fun applyRecents(activity: Activity, domain: String) {
        val label = TelosAppLabels.forDomain(activity, domain)
        activity.title = label
        val res = TelosAppIcons.forDomain(domain)
        val bmp = res?.let { bitmap(activity, it) }
        runCatching {
            @Suppress("DEPRECATION")
            if (bmp != null) {
                activity.setTaskDescription(ActivityManager.TaskDescription(label, bmp))
            } else {
                activity.setTaskDescription(ActivityManager.TaskDescription(label))
            }
        }
    }

    fun decorate(builder: NotificationCompat.Builder, context: Context, domain: String): NotificationCompat.Builder {
        val small = glyph(domain)
        if (small != null) builder.setSmallIcon(small)
        // Accent follows the active Telos style (sync snapshot; Calm default
        // before the first themed window). Not colorized: system keeps control
        // of the notification background.
        builder.setColor(TelosThemeSnapshot.read(context).accent)
        largeIcon(context, domain)?.let { builder.setLargeIcon(it) }
        return builder
    }
}
