package de.mm20.launcher2.ui.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

// INVARIANT: the last pointer-up has no centroid. Never feed an unspecified point to a layer.
internal fun validViewerGesture(center: Offset, factor: Float): Boolean =
    center != Offset.Unspecified && center.x.isFinite() && center.y.isFinite() &&
        factor.isFinite() && factor > 0f

// INVARIANT: a letterboxed axis stays centered until the image fills that axis.
internal fun viewerPanLimit(view: Size, aspect: Float, scale: Float): Offset {
    val fit = if (aspect.isFinite() && aspect > 0f) {
        Size(minOf(view.width, view.height * aspect), minOf(view.height, view.width / aspect))
    } else view
    return Offset(
        (fit.width * scale - view.width).coerceAtLeast(0f) / 2f,
        (fit.height * scale - view.height).coerceAtLeast(0f) / 2f,
    )
}
