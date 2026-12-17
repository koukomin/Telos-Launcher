package de.mm20.launcher2.icons

import android.graphics.drawable.AdaptiveIconDrawable

/** Keeps adaptive layers separate without changing the caller's theming or badge policy. */
fun AdaptiveIconDrawable.toStaticLauncherIcon(
    foregroundScale: Float = 1.5f,
    includeBackground: Boolean = true,
): StaticLauncherIcon = StaticLauncherIcon(
    foregroundLayer = foreground?.let { StaticIconLayer(icon = it, scale = foregroundScale) }
        ?: TransparentLayer,
    backgroundLayer = (if (includeBackground) background else null)?.let {
        StaticIconLayer(icon = it, scale = 1.5f)
    } ?: TransparentLayer,
)
