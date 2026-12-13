package de.mm20.launcher2.search

import android.content.Context
import android.graphics.drawable.ColorDrawable
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon

/** Builds a maskable launcher icon from an unmasked foreground and a solid background. */
object VirtualAppIcon {
    fun adaptive(
        context: Context,
        @DrawableRes foreground: Int,
        backgroundColor: Int,
        foregroundScale: Float = 1f,
    ): LauncherIcon? {
        val drawable = ContextCompat.getDrawable(context, foreground) ?: return null
        return StaticLauncherIcon(
            foregroundLayer = StaticIconLayer(drawable, foregroundScale),
            backgroundLayer = StaticIconLayer(ColorDrawable(backgroundColor), 1f),
        )
    }

}
