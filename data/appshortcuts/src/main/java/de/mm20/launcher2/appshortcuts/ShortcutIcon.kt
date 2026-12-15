package de.mm20.launcher2.appshortcuts

import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import de.mm20.launcher2.icons.ColorLayer
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.TintedIconLayer
import de.mm20.launcher2.icons.TransparentLayer
import de.mm20.launcher2.ktx.isAtLeastApiLevel

internal fun shortcutIcon(icon: Drawable, themed: Boolean): StaticLauncherIcon {
    if (icon is AdaptiveIconDrawable) {
        if (themed && isAtLeastApiLevel(33) && icon.monochrome != null) {
            return StaticLauncherIcon(
                foregroundLayer = TintedIconLayer(
                    scale = 1f,
                    icon = icon.monochrome!!,
                ),
                backgroundLayer = ColorLayer()
            )
        }
        return StaticLauncherIcon(
            foregroundLayer = icon.foreground?.let {
                StaticIconLayer(
                    icon = it,
                    scale = 1.5f,
                )
            } ?: TransparentLayer,
            backgroundLayer = icon.background?.let {
                StaticIconLayer(
                    icon = it,
                    scale = 1.5f,
                )
            } ?: TransparentLayer,
        )
    }
    return StaticLauncherIcon(
        foregroundLayer = StaticIconLayer(
            icon = icon,
            scale = 1f
        ),
        backgroundLayer = TransparentLayer
    )
}
