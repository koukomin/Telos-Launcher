package de.mm20.launcher2.ui.media.photos

import android.graphics.ColorMatrix
import de.mm20.launcher2.i18n.R as I18nR

internal val photoFilterLabels = listOf(I18nR.string.au_viewer_filter_original, I18nR.string.au_viewer_filter_mono, I18nR.string.au_viewer_filter_sepia, I18nR.string.au_viewer_filter_warm, I18nR.string.au_viewer_filter_cool, I18nR.string.au_viewer_filter_invert)

internal fun photoFilterMatrix(filter: Int): ColorMatrix {
    val m = ColorMatrix()
    when (filter) {
        1 -> m.postConcat(ColorMatrix().apply { setSaturation(0f) })
        2 -> m.postConcat(ColorMatrix(floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f)))
        3 -> m.postConcat(ColorMatrix().apply { setScale(1.1f, 1.0f, 0.88f, 1f) })
        4 -> m.postConcat(ColorMatrix().apply { setScale(0.9f, 1.0f, 1.12f, 1f) })
        5 -> m.postConcat(ColorMatrix(floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f)))
    }
    return m
}
