package de.mm20.launcher2.search

import android.content.Context
import android.graphics.drawable.ColorDrawable
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon

/** Builds a maskable launcher icon from an unmasked foreground and a solid background. */
// INVARIANT: launcher tiles use a white foreground + opaque plate so IconShape can clip them.
// Baked circular `_full` vectors stay Store/catalog assets only.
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

    fun tile(
        context: Context,
        domain: String,
        @DrawableRes fallback: Int,
    ): LauncherIcon? {
        val res = TelosAppIcons.foreground(domain) ?: fallback
        return adaptive(context, res, TelosAppAccents.argb(domain))
    }

    fun tileOnPlate(
        context: Context,
        domain: String,
        @DrawableRes fallback: Int,
        backgroundColor: Int,
    ): LauncherIcon? {
        val res = TelosAppIcons.foreground(domain) ?: fallback
        return adaptive(context, res, backgroundColor)
    }
}
