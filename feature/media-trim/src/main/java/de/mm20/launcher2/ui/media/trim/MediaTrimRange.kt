package de.mm20.launcher2.ui.media.trim

import java.util.Locale

/** Pure range/format policy for the trimmer, kept Android-free so it is unit-testable. */
internal object MediaTrimRange {
    /** Shortest clip the muxer is asked to produce; below this a range is treated as empty. */
    const val MIN_CLIP_MS = 100L

    private const val MIN_BUFFER_BYTES = 64 * 1024
    private const val MAX_BUFFER_BYTES = 8 * 1024 * 1024

    fun isValid(startMs: Long, endMs: Long, durationMs: Long): Boolean =
        startMs >= 0L &&
            endMs - startMs >= MIN_CLIP_MS &&
            (durationMs <= 0L || (startMs < durationMs && endMs <= durationMs))

    /** Clamps a slider range into [0, durationMs] (or just non-negative when duration is unknown). */
    fun clamp(startMs: Long, endMs: Long, durationMs: Long): LongRange {
        val max = if (durationMs > 0L) durationMs else Long.MAX_VALUE
        val start = startMs.coerceIn(0L, max)
        val end = endMs.coerceIn(start, max)
        return start..end
    }

    /** Sample buffer size: honour the track hint, but never allocate an unbounded buffer. */
    fun bufferSizeFor(maxInputSize: Int?): Int =
        (maxInputSize ?: MIN_BUFFER_BYTES).coerceIn(MIN_BUFFER_BYTES, MAX_BUFFER_BYTES)

    fun formatTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSec = safe / 1000
        return String.format(Locale.ROOT, "%02d:%02d.%03d", totalSec / 60, totalSec % 60, safe % 1000)
    }
}
