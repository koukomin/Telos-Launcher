package de.mm20.launcher2.ui.desktopmode

import android.content.Context
import android.graphics.Rect

internal fun freeformBounds(context: Context, launchCount: Int): Rect {
    val metrics = context.resources.displayMetrics
    val width = (metrics.widthPixels * 0.6f).toInt()
    val height = (metrics.heightPixels * 0.65f).toInt()
    val stepPx = (32 * metrics.density).toInt()
    val step = (launchCount % 6) + 1
    val left = stepPx * step
    val top = stepPx * step
    return Rect(left, top, left + width, top + height)
}
