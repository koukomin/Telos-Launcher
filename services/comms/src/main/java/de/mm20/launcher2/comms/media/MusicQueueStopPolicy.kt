package de.mm20.launcher2.comms.media

/** Do not stop the service for a snapshot that playback has already superseded. */
internal object MusicQueueStopPolicy {
    fun mayStop(savedRevision: Long, currentRevision: Long, playing: Boolean, playRequested: Boolean, waiting: Boolean, unchanged: Boolean): Boolean =
        savedRevision == currentRevision && !playing && !playRequested && !waiting && unchanged
}
