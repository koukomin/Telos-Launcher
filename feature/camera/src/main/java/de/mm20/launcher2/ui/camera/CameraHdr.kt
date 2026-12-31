package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.hdrLuminance
import de.mm20.launcher2.services.camera.hdrEdgeMoved

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Fuse display-referred JPEG brackets conservatively. Unmatched regions retain the middle exposure. */
internal fun fuseCameraBracket(base: Bitmap, files: List<File>, sample: Int) {
    val width = base.width
    val height = base.height
    val baseline = IntArray(width * height)
    val pixels = IntArray(baseline.size)
    base.getPixels(baseline, 0, width, 0, 0, width, height)
    val row = IntArray(width)
    for ((index, file) in files.withIndex()) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (!CameraImageSizing.acceptsBracket(bounds.outWidth, bounds.outHeight, sample)) continue
        val frame = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: continue
        try {
            if (frame.width != width || frame.height != height || min(width, height) < 48) continue
            frame.getPixels(pixels, 0, width, 0, 0, width, height)
            // Compare local edge direction, which is stable across exposure changes.
            var best = Double.POSITIVE_INFINITY
            var dx = 0
            var dy = 0
            val stride = (min(width, height) / 40).coerceAtLeast(4)
            val offsets = intArrayOf(2, 2 * width)
            for (shiftY in -8..8) for (shiftX in -8..8) {
                var disagree = 0
                var edges = 0
                for (y in 10 until height - 12 step stride) for (x in 10 until width - 12 step stride) {
                    val a = y * width + x
                    val b = a + shiftY * width + shiftX
                    for (offset in offsets) {
                        val gradient = hdrLuminance(baseline[a + offset]) - hdrLuminance(baseline[a])
                        if (abs(gradient) < 6) continue
                        val other = hdrLuminance(pixels[b + offset]) - hdrLuminance(pixels[b])
                        edges++
                        if (gradient * other <= 0) disagree++
                    }
                }
                if (edges < 24) continue
                val score = disagree.toDouble() / edges + .0002 * (abs(shiftX) + abs(shiftY))
                if (score < best) { best = score; dx = shiftX; dy = shiftY }
            }
            if (best > .25) continue
            for (y in 0 until height) {
                if (y + dy !in 0 until height) continue
                base.getPixels(row, 0, width, 0, y, width, 1)
                for (x in 0 until width) {
                    if (x + dx !in 0 until width) continue
                    val c = baseline[y * width + x]
                    val d = pixels[(y + dy) * width + x + dx]
                    val luma = hdrLuminance(c)
                    val delta = hdrLuminance(d) - luma
                    val amount = if (index == 0 && delta in -130..-3) ((luma - 165) / 90f).coerceIn(0f, 1f)
                        else if (index == 1 && delta in 3..130) ((90 - luma) / 90f).coerceIn(0f, 1f) else 0f
                    if (amount <= 0f) continue
                    // Reject local edges that move independently of the global alignment.
                    if (x <= 0 || x >= width - 1 || x + dx !in 1 until width - 1 ||
                        y <= 0 || y >= height - 1 || y + dy !in 1 until height - 1) continue
                    val reference = y * width + x
                    val aligned = (y + dy) * width + x + dx
                    if (hdrEdgeMoved(baseline, pixels, reference, aligned, width)) continue
                    var out = 0xff000000.toInt()
                    for (shift in 0..16 step 8) {
                        val a = c ushr shift and 255
                        val b = d ushr shift and 255
                        out = out or ((a + .55f * amount * (b - a)).roundToInt() shl shift)
                    }
                    row[x] = out
                }
                base.setPixels(row, 0, width, 0, y, width, 1)
            }
        } finally { frame.recycle() }
    }
}
