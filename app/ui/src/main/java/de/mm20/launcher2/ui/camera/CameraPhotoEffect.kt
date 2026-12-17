package de.mm20.launcher2.ui.camera

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import kotlin.math.hypot
import kotlin.math.roundToInt

internal enum class CameraPhotoEffect { None, StarBurst, TiltShift }

internal data class CameraHighlight(val x: Int, val y: Int, val contrast: Int)

// INVARIANT: Only isolated bright points get rays. A uniformly bright sky must not produce stars.
internal fun cameraHighlights(luma: IntArray, width: Int, height: Int): List<CameraHighlight> {
    if (width < 7 || height < 7 || width.toLong() * height != luma.size.toLong()) return emptyList()
    val candidates = ArrayList<CameraHighlight>()
    for (y in 3 until height - 3) for (x in 3 until width - 3) {
        val level = luma[y * width + x]
        if (level < 225) continue
        val neighborhood = (luma[(y - 3) * width + x] + luma[(y + 3) * width + x] +
            luma[y * width + x - 3] + luma[y * width + x + 3]) / 4
        if (level - neighborhood < 65) continue
        val peak = (-1..1).all { dy -> (-1..1).all { dx -> luma[(y + dy) * width + x + dx] <= level } }
        if (peak) candidates += CameraHighlight(x, y, level - neighborhood)
    }
    val accepted = ArrayList<CameraHighlight>(6)
    val spacing = minOf(width, height) / 9f
    for (point in candidates.sortedByDescending(CameraHighlight::contrast)) {
        if (accepted.all { hypot((it.x - point.x).toFloat(), (it.y - point.y).toFloat()) > spacing }) {
            accepted += point
            if (accepted.size == 6) break
        }
    }
    return accepted
}

private fun Bitmap.effectSample(longSide: Int): Bitmap {
    val scale = (longSide.toFloat() / maxOf(width, height)).coerceAtMost(1f)
    // Always allocate a small copy: the output canvas must never sample its own target.
    val sample = Bitmap.createBitmap((width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    Canvas(sample).drawBitmap(this, null, android.graphics.Rect(0, 0, sample.width, sample.height), Paint(Paint.FILTER_BITMAP_FLAG))
    return sample
}

internal fun applyCameraPhotoEffect(bitmap: Bitmap, effect: CameraPhotoEffect, focusY: Float) {
    when (effect) {
        CameraPhotoEffect.None -> Unit
        CameraPhotoEffect.StarBurst -> {
            val sample = bitmap.effectSample(240)
            try {
                val pixels = IntArray(sample.width * sample.height)
                sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
                val luma = IntArray(pixels.size) { i ->
                    val pixel = pixels[i]
                    (54 * Color.red(pixel) + 183 * Color.green(pixel) + 19 * Color.blue(pixel)) / 256
                }
                val canvas = Canvas(bitmap)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                val size = minOf(bitmap.width, bitmap.height).toFloat()
                for (point in cameraHighlights(luma, sample.width, sample.height)) {
                    val x = (point.x + .5f) * bitmap.width / sample.width
                    val y = (point.y + .5f) * bitmap.height / sample.height
                    val length = size * (.04f + .1f * point.contrast / 255f)
                    for (ray in 0 until 8) {
                        val angle = ray * Math.PI / 4
                        val endX = x + kotlin.math.cos(angle).toFloat() * length
                        val endY = y + kotlin.math.sin(angle).toFloat() * length
                        paint.strokeWidth = (size * if (ray % 2 == 0) .0023f else .0013f).coerceAtLeast(1f)
                        paint.shader = LinearGradient(x, y, endX, endY, intArrayOf(Color.WHITE, 0x66FFF0D0, 0x00FFF0D0),
                            floatArrayOf(0f, .27f, 1f), Shader.TileMode.CLAMP)
                        canvas.drawLine(x, y, endX, endY, paint)
                    }
                }
            } finally { sample.recycle() }
        }
        CameraPhotoEffect.TiltShift -> {
            val sample = bitmap.effectSample(72)
            try {
                val h = bitmap.height.toFloat()
                val focus = focusY.coerceIn(0f, 1f)
                val blurred = BitmapShader(sample, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                blurred.setLocalMatrix(Matrix().apply {
                    setScale(bitmap.width.toFloat() / sample.width, h / sample.height)
                })
                val fade = LinearGradient(0f, (focus - .33f) * h, 0f, (focus + .33f) * h,
                    intArrayOf(Color.BLACK, Color.TRANSPARENT, Color.TRANSPARENT, Color.BLACK),
                    floatArrayOf(0f, .32f, .68f, 1f), Shader.TileMode.CLAMP)
                Canvas(bitmap).drawRect(0f, 0f, bitmap.width.toFloat(), h,
                    Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = ComposeShader(blurred, fade, PorterDuff.Mode.DST_IN) })
            } finally { sample.recycle() }
        }
    }
}
