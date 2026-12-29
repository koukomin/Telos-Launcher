package de.mm20.launcher2.ui.camera

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

// INVARIANT: preserve the short exposure's linear scale and Bayer phase in the output DNG.
internal fun rawBracket(ns: Long, min: Long, max: Long): List<Long>? {
    if (ns !in 1..125_000_000L || ns / 4 < min || ns * 2 > max) return null
    return listOf(ns / 4, ns, ns, ns * 2)
}

internal class RawFusion(
    private val width: Int, private val height: Int, private val black: IntArray, private val white: Int,
) {
    private val count = width * height
    val data: ByteBuffer = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder())
    private val pixels = data.asShortBuffer()
    private val weights = ByteArray(count)

    init {
        require(black.size == 4 && black.all { it in 0 until white } && white <= 65535)
    }

    fun add(buffer: ByteBuffer, stride: Int, ratio: Double, first: Boolean) {
        require(stride >= width * 2 && stride % 2 == 0 && ratio in 1.0..10.0)
        val src = buffer.slice().order(ByteOrder.nativeOrder()).asShortBuffer()
        val pitch = stride / 2
        require(src.remaining() >= (height - 1) * pitch + width)
        if (first) {
            for (y in 0 until height) for (x in 0 until width) {
                pixels.put(y * width + x, src.get(y * pitch + x))
            }
            return
        }
        // Estimate translation on same-colour samples, excluding saturated highlights.
        val scale = (4096 / ratio).toInt()
        var best = Long.MAX_VALUE
        var dx = 0
        var dy = 0
        for (sy in -12..12 step 2) for (sx in -12..12 step 2) {
            var cost = 0L
            var samples = 0
            for (y in 16 until height - 16 step 32) for (x in 17 until width - 16 step 32) {
                val b = src.get((y + sy) * pitch + x + sx).toInt() and 65535
                if (b >= white * 97 / 100) continue
                val a = pixels.get(y * width + x).toInt() and 65535
                cost += minOf(white / 16, abs(a - black[1] - ((b - black[1]) * scale shr 12)))
                samples++
            }
            if (samples < 16) continue
            val score = cost * 128 / samples + abs(sx) + abs(sy)
            if (score < best) { best = score; dx = sx; dy = sy }
        }
        if (best == Long.MAX_VALUE) return
        val weight = ratio.toInt().coerceAtLeast(1)
        for (y in maxOf(0, -dy) until minOf(height, height - dy)) {
            for (x in maxOf(0, -dx) until minOf(width, width - dx)) {
                val i = y * width + x
                val floor = black[(y and 1) * 2 + (x and 1)]
                val b = src.get((y + dy) * pitch + x + dx).toInt() and 65535
                if (b >= white * 97 / 100) continue
                val a = pixels.get(i).toInt() and 65535
                val mapped = (floor + (((b - floor) * scale + 2048) shr 12)).coerceIn(0, white)
                if (abs(mapped - a) > white / 64 + abs(a - floor) / 8) continue
                val previous = 1 + weights[i]
                val total = previous + weight
                pixels.put(i, ((a * previous + mapped * weight + total / 2) / total).toShort())
                weights[i] = (total - 1).toByte()
            }
        }
    }
}

// Lift dark midtones on the short-exposure render with a smooth shoulder at white.
internal fun renderRawPixel(rgb: Int, left: Int, right: Int): Int {
    fun luma(c: Int) = ((c ushr 16 and 255) + 2 * (c ushr 8 and 255) + (c and 255)) shr 2
    val level = luma(rgb)
    val detail = ((2 * level - luma(left) - luma(right)) / 12).coerceIn(-3, 3)
    val gain = 510f / (255 + level)
    var out = 0xff000000.toInt()
    for (shift in 0..16 step 8) {
        val c = rgb ushr shift and 255
        val value = (c * gain + 0.5f).toInt() + detail
        out = out or (value.coerceIn(0, 255) shl shift)
    }
    return out
}
