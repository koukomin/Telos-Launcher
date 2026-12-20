package de.mm20.launcher2.comms.youtube

/** Allow one refresh of an expired audio stream without looping on provider errors. */
internal class YouTubeStreamRecovery {
    private var attemptedTrack: String? = null

    fun onTrackChanged(trackId: String?) {
        if (attemptedTrack != trackId) attemptedTrack = null
    }

    fun claim(trackId: String, audioOnly: Boolean, wantsPlayback: Boolean, response: Int?): Boolean {
        if (trackId.isBlank() || !audioOnly || !wantsPlayback || (response != 403 && response != 410) ||
            attemptedTrack == trackId
        ) return false
        attemptedTrack = trackId
        return true
    }
}
