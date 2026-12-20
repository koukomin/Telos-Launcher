package de.mm20.launcher2.comms.youtube

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeStreamRecoveryTest {
    @Test fun refreshesExpiredAudioOnlyOnceEvenAfterReplacingItsUrl() {
        val recovery = YouTubeStreamRecovery()
        assertTrue(recovery.claim("song", true, true, 403))
        recovery.onTrackChanged("song")
        assertFalse(recovery.claim("song", true, true, 410))
        recovery.onTrackChanged("next")
        assertTrue(recovery.claim("next", true, true, 410))
    }

    @Test fun doesNotRetryPausedPlaybackVideosOrOtherServerFailures() {
        val recovery = YouTubeStreamRecovery()
        assertFalse(recovery.claim("song", true, false, 403))
        assertFalse(recovery.claim("video", false, true, 403))
        assertFalse(recovery.claim("song", true, true, 503))
        assertTrue(recovery.claim("song", true, true, 410))
    }
}
