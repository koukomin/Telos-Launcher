package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Test

class HeadsetResumePolicyTest {
    private data class Session(val played: Long, val eligible: Boolean = true)

    @Test fun nextResumesTheLatestAllowedSessionWithHistory() {
        val radio = Session(5)
        val youtubeMusic = Session(7, eligible = false)
        val music = Session(4)
        val emptyOrigin = Session(0)
        assertSame(radio, latestHeadsetResume(
            listOf(youtubeMusic, emptyOrigin, radio, music), emptyOrigin, false, Session::played, Session::eligible,
        ))
    }

    @Test fun nextDoesNotStartAnUnplayedQueueButPlayCan() {
        val origin = Session(0)
        val entries = listOf(origin, Session(0))
        assertNull(latestHeadsetResume(entries, origin, false, Session::played, Session::eligible))
        assertSame(origin, latestHeadsetResume(entries, origin, true, Session::played, Session::eligible))
    }

    @Test fun aSecondToggleOnlyMatchesTheSameDeviceWithinTheResumeBurst() {
        val burst = HeadsetResumeBurst(300)
        assertFalse(burst.contains(7, 1000))
        burst.start(7, 1000)
        assertTrue(burst.contains(7, 1190))
        assertFalse(burst.contains(6, 1190))
        assertFalse(burst.contains(7, 1310))
        assertFalse(burst.contains(7, 990))
    }
}
