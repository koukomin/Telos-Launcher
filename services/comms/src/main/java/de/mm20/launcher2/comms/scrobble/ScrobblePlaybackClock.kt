package de.mm20.launcher2.comms.scrobble

/** Accumulates only playing intervals using a monotonic clock supplied by the caller. */
internal class ScrobblePlaybackClock {
    var playedMs: Long = 0L
        private set
    private var playingSince: Long? = null

    fun update(now: Long, playing: Boolean) {
        playingSince?.let { playedMs += (now - it).coerceAtLeast(0L) }
        playingSince = if (playing) now else null
    }

    fun reset(now: Long, playing: Boolean) {
        playedMs = 0L
        playingSince = if (playing) now else null
    }
}
