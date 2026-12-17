package de.mm20.launcher2.ui.performance

/** Rolling windows use frame duration against the display deadline, not a fixed 60 Hz target. */
internal class ScrollFramePolicy(private val windowSize: Int = 60) {
    data class Window(val frames: Int, val lateFrames: Int, val averageNanos: Long, val reduced: Boolean,
                      val percentile95Nanos: Long = 0, val droppedReports: Int = 0)

    private var frames = 0
    private var late = 0
    private var totalNanos = 0.0
    private var slowWindows = 0
    private var fastWindows = 0
    private var reduced = false
    private val durations = LongArray(windowSize)
    private var droppedReports = 0

    fun noteDropped(count: Int) {
        if (count > 0) droppedReports = (droppedReports.toLong() + count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    // INVARIANT: isolated slow frames must not switch the appearance back and forth.
    fun record(durationNanos: Long, deadlineNanos: Long): Window? {
        if (durationNanos <= 0 || deadlineNanos <= 0) return null
        durations[frames] = durationNanos
        frames++
        totalNanos += durationNanos.toDouble()
        if (durationNanos > deadlineNanos) late++
        if (frames < windowSize) return null
        val ratio = late.toFloat() / frames
        if (droppedReports > 0) {
            // Missing callbacks make the sample unsuitable for changing quality.
            slowWindows = 0
            fastWindows = 0
        } else if (ratio >= 0.4f) {
            slowWindows++
            fastWindows = 0
            if (slowWindows >= 2) reduced = true
        } else if (ratio <= 0.15f) {
            fastWindows++
            slowWindows = 0
            if (fastWindows >= 4) reduced = false
        } else {
            slowWindows = 0
            fastWindows = 0
        }
        val sorted = durations.copyOf(frames).apply { sort() }
        val p95Index = ((frames * 95L + 99L) / 100L - 1L).toInt()
        val result = Window(frames, late, (totalNanos / frames).toLong(), reduced, sorted[p95Index], droppedReports)
        frames = 0
        late = 0
        totalNanos = 0.0
        droppedReports = 0
        return result
    }

    fun reset() {
        frames = 0
        late = 0
        totalNanos = 0.0
        slowWindows = 0
        fastWindows = 0
        reduced = false
        droppedReports = 0
    }
}
