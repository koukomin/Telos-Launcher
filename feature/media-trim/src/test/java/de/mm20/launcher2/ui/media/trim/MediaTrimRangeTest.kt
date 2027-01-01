package de.mm20.launcher2.ui.media.trim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTrimRangeTest {
    @Test fun validRangeInsideDuration() {
        assertTrue(MediaTrimRange.isValid(0L, 5_000L, 10_000L))
        assertTrue(MediaTrimRange.isValid(9_000L, 10_000L, 10_000L))
    }

    @Test fun rejectsEmptyInvertedAndOutOfBoundsRanges() {
        assertFalse(MediaTrimRange.isValid(5_000L, 5_000L, 10_000L))
        assertFalse(MediaTrimRange.isValid(6_000L, 5_000L, 10_000L))
        assertFalse(MediaTrimRange.isValid(-1L, 5_000L, 10_000L))
        assertFalse(MediaTrimRange.isValid(0L, 10_001L, 10_000L))
        assertFalse(MediaTrimRange.isValid(10_000L, 11_000L, 10_000L))
        assertFalse(MediaTrimRange.isValid(0L, MediaTrimRange.MIN_CLIP_MS - 1, 10_000L))
    }

    @Test fun unknownDurationStillNeedsAPositiveRange() {
        assertTrue(MediaTrimRange.isValid(0L, 5_000L, 0L))
        assertFalse(MediaTrimRange.isValid(5_000L, 5_000L, 0L))
    }

    @Test fun clampKeepsRangeOrderedAndInsideDuration() {
        assertEquals(0L..10_000L, MediaTrimRange.clamp(-500L, 99_000L, 10_000L))
        assertEquals(8_000L..8_000L, MediaTrimRange.clamp(8_000L, 1_000L, 10_000L))
        assertEquals(0L..5_000L, MediaTrimRange.clamp(-1L, 5_000L, 0L))
    }

    @Test fun bufferSizeIsBounded() {
        assertEquals(64 * 1024, MediaTrimRange.bufferSizeFor(null))
        assertEquals(64 * 1024, MediaTrimRange.bufferSizeFor(1))
        assertEquals(8 * 1024 * 1024, MediaTrimRange.bufferSizeFor(Int.MAX_VALUE))
        assertEquals(1024 * 1024, MediaTrimRange.bufferSizeFor(1024 * 1024))
    }

    @Test fun formatTimeIsStableAndNonNegative() {
        assertEquals("00:00.000", MediaTrimRange.formatTime(0L))
        assertEquals("00:00.000", MediaTrimRange.formatTime(-5L))
        assertEquals("01:05.250", MediaTrimRange.formatTime(65_250L))
        assertEquals("61:01.000", MediaTrimRange.formatTime(3_661_000L))
    }
}
