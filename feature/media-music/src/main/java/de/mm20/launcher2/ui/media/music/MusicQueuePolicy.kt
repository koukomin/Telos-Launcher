package de.mm20.launcher2.ui.media.music

/**
 * Pure playback/queue decisions shared by the music player UI and its ViewModel,
 * kept free of Android/Media3 types so they can be unit-tested directly.
 */
object MusicQueuePolicy {

    /** Index to start a queue of [size] items at, or null when there is nothing to play. */
    fun startIndex(size: Int, requested: Int): Int? =
        if (size <= 0) null else requested.coerceIn(0, size - 1)

    /** A seek target clamped to the track; an unknown/non-positive duration only floors at 0. */
    fun clampSeekMs(positionMs: Long, durationMs: Long): Long =
        if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)

    /** "Previous" restarts the track once it has played a little, like other players. */
    fun shouldRestartOnPrevious(positionMs: Long): Boolean = positionMs > 3_000L

    /** Next repeat mode in the off -> all -> one -> off cycle. */
    fun nextRepeatMode(current: Int, off: Int, all: Int, one: Int): Int = when (current) {
        off -> all
        all -> one
        else -> off
    }

    /**
     * Index of the synced-lyrics line active at [positionMs]: the last line that has
     * started, 0 before the first line, and -1 when there are no lines at all.
     * [lineTimesMs] is expected in ascending order, as delivered by the lyrics source.
     */
    fun activeLyricsIndex(lineTimesMs: List<Long>, positionMs: Long): Int {
        if (lineTimesMs.isEmpty()) return -1
        val idx = lineTimesMs.indexOfLast { it <= positionMs }
        return if (idx >= 0) idx else 0
    }

    /** Progress fraction in 0f..1f; 0 when the duration is unknown. */
    fun progressFraction(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}
