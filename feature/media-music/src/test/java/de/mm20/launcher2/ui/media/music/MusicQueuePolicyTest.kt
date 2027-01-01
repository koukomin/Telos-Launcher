package de.mm20.launcher2.ui.media.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicQueuePolicyTest {

    @Test fun startIndex_emptyQueuePlaysNothing() {
        assertNull(MusicQueuePolicy.startIndex(0, 0))
        assertNull(MusicQueuePolicy.startIndex(-1, 3))
    }

    @Test fun startIndex_clampsIntoQueue() {
        assertEquals(0, MusicQueuePolicy.startIndex(5, -2))
        assertEquals(2, MusicQueuePolicy.startIndex(5, 2))
        assertEquals(4, MusicQueuePolicy.startIndex(5, 99))
    }

    @Test fun clampSeekMs_boundsAndUnknownDuration() {
        assertEquals(0L, MusicQueuePolicy.clampSeekMs(-500L, 10_000L))
        assertEquals(10_000L, MusicQueuePolicy.clampSeekMs(99_000L, 10_000L))
        assertEquals(4_000L, MusicQueuePolicy.clampSeekMs(4_000L, 0L))
        assertEquals(0L, MusicQueuePolicy.clampSeekMs(-1L, -1L))
    }

    @Test fun previous_restartsOnlyAfterThreshold() {
        assertFalse(MusicQueuePolicy.shouldRestartOnPrevious(0L))
        assertFalse(MusicQueuePolicy.shouldRestartOnPrevious(3_000L))
        assertTrue(MusicQueuePolicy.shouldRestartOnPrevious(3_001L))
    }

    @Test fun repeatCycle_offAllOneOff() {
        // Media3 Player.REPEAT_MODE_* values: OFF=0, ONE=1, ALL=2
        assertEquals(2, MusicQueuePolicy.nextRepeatMode(0, off = 0, all = 2, one = 1))
        assertEquals(1, MusicQueuePolicy.nextRepeatMode(2, off = 0, all = 2, one = 1))
        assertEquals(0, MusicQueuePolicy.nextRepeatMode(1, off = 0, all = 2, one = 1))
        assertEquals(0, MusicQueuePolicy.nextRepeatMode(99, off = 0, all = 2, one = 1))
    }

    @Test fun activeLyricsIndex_beforeBetweenAfterAndEmpty() {
        val times = listOf(1_000L, 5_000L, 9_000L)
        assertEquals(-1, MusicQueuePolicy.activeLyricsIndex(emptyList(), 0L))
        assertEquals(0, MusicQueuePolicy.activeLyricsIndex(times, 0L))
        assertEquals(0, MusicQueuePolicy.activeLyricsIndex(times, 1_000L))
        assertEquals(1, MusicQueuePolicy.activeLyricsIndex(times, 8_999L))
        assertEquals(2, MusicQueuePolicy.activeLyricsIndex(times, 60_000L))
    }

    @Test fun progressFraction_clampedAndUnknownDuration() {
        assertEquals(0f, MusicQueuePolicy.progressFraction(5_000L, 0L), 0.001f)
        assertEquals(0.5f, MusicQueuePolicy.progressFraction(5_000L, 10_000L), 0.001f)
        assertEquals(1f, MusicQueuePolicy.progressFraction(50_000L, 10_000L), 0.001f)
        assertEquals(0f, MusicQueuePolicy.progressFraction(-5_000L, 10_000L), 0.001f)
    }

    @Test fun formatDuration_minutesAndHours() {
        assertEquals("0:00", formatDuration(0L))
        assertEquals("0:00", formatDuration(-5_000L))
        assertEquals("3:05", formatDuration(185_000L))
        assertEquals("1:02:03", formatDuration(3_723_000L))
    }
}
