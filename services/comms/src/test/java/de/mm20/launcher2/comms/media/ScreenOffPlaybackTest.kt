package de.mm20.launcher2.comms.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenOffPlaybackTest {
    @Test
    fun pausesOnlyWhenPrefOnAndPlaying() {
        assertTrue(ScreenOffPlayback.shouldPause(prefOn = true, playWhenReady = true))
        assertFalse(ScreenOffPlayback.shouldPause(prefOn = false, playWhenReady = true))
        assertFalse(ScreenOffPlayback.shouldPause(prefOn = true, playWhenReady = false))
    }

    @Test
    fun resumesOnlyWhatThisGatePaused() {
        assertTrue(ScreenOffPlayback.shouldResume(prefOn = true, pausedByGate = true))
        assertFalse(ScreenOffPlayback.shouldResume(prefOn = true, pausedByGate = false))
        assertFalse(ScreenOffPlayback.shouldResume(prefOn = false, pausedByGate = true))
    }
}
