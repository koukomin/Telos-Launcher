package de.mm20.launcher2.comms.scrobble

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrobblePlaybackClockTest {
    @Test fun pauseIncludesTheFinalIntervalButExcludesTimePaused() {
        val clock = ScrobblePlaybackClock()
        clock.reset(0, true)
        clock.update(5_000, true)
        clock.update(8_000, false)
        assertEquals(8_000L, clock.playedMs)
        clock.update(60_000, true)
        clock.update(62_000, false)
        assertEquals(10_000L, clock.playedMs)
    }

    @Test fun changingTracksStartsAFreshInterval() {
        val clock = ScrobblePlaybackClock()
        clock.reset(1_000, true)
        clock.update(9_000, false)
        assertEquals(8_000L, clock.playedMs)
        clock.reset(9_000, true)
        clock.update(10_500, true)
        assertEquals(1_500L, clock.playedMs)
    }

    @Test fun startingWhilePausedDoesNotCountUntilPlaybackStarts() {
        val clock = ScrobblePlaybackClock()
        clock.reset(0, false)
        clock.update(20_000, false)
        clock.update(30_000, true)
        clock.update(35_000, false)
        assertEquals(5_000L, clock.playedMs)
    }
}
