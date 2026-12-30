package de.mm20.launcher2.ui.camera

/** Power-of-two decoder sampling keeps conversion allocations bounded even for oversized OEM JPEGs. */
internal object CameraImageSizing {
    // INVARIANT: 4096 x 3072 must fit at half size instead of falling to quarter size.
    const val HDR_PIXELS = 3_200_000L

    // INVARIANT: prefer a sensor-shaped JPEG before comparing pixel counts within the budget.
    fun pairRank(width: Int, height: Int, rawWidth: Int, rawHeight: Int): Long {
        val area = width.toLong() * height
        if (area > 12_600_000L) return -area
        val error = kotlin.math.abs(width.toLong() * rawHeight - height.toLong() * rawWidth)
        return area + if (error * 100 <= height.toLong() * rawWidth) 12_600_000L else 0L
    }

    fun acceptsBracket(width: Int, height: Int, sample: Int) =
        width in 1..100_000 && height in 1..100_000 && sampleSize(width, height, HDR_PIXELS) <= sample

    // INVARIANT: keep a quarter turn only if the decoder has not swapped the image axes.
    fun renderOrientation(source: Int, sourceWidth: Int, sourceHeight: Int, width: Int, height: Int): Int {
        if (source !in 5..8 || sourceWidth <= 0 || sourceHeight <= 0) return 1
        return if ((sourceWidth > sourceHeight) == (width > height)) source else 1
    }

    fun sampleSize(width: Int, height: Int, maxPixels: Long): Int {
        require(width in 1..100_000 && height in 1..100_000 && maxPixels > 0)
        var sample = 1
        while (((width.toLong() + sample - 1) / sample) * ((height.toLong() + sample - 1) / sample) > maxPixels) {
            sample *= 2
        }
        return sample
    }
}
