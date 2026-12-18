package de.mm20.launcher2.ui.media.hub

/** A rail must leave enough readable width and height after insets and user font scaling. */
internal fun useMediaRail(widthDp: Float, heightDp: Float, fontScale: Float): Boolean =
    widthDp >= 840f * fontScale && heightDp >= 480f * fontScale

/** Large text on a narrow window needs a labeled picker and fewer bottom controls. */
internal fun useCompactMediaSources(widthDp: Float, fontScale: Float): Boolean =
    fontScale >= 1.75f && widthDp / fontScale < 450f
