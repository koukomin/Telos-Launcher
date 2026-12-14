package de.mm20.launcher2.comms.media

/** Count each item transition once, only after it is actually playing. */
internal class MusicPlayOccurrence {
    private var recorded = false

    // INVARIANT: Loading or resuming a paused item must not create extra history entries.
    fun shouldRecord(transitioned: Boolean, playing: Boolean, validId: Boolean): Boolean {
        if (transitioned) recorded = false
        if (!playing || !validId || recorded) return false
        recorded = true
        return true
    }
}
