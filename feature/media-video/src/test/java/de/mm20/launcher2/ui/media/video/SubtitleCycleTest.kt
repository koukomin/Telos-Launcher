package de.mm20.launcher2.ui.media.video

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleCycleTest {
    @Test fun cyclesBothWaysThroughOffAndAllTracks() {
        assertEquals(0, nextSubtitleIndex(-1, 2, 1))
        assertEquals(1, nextSubtitleIndex(0, 2, 1))
        assertEquals(-1, nextSubtitleIndex(1, 2, 1))
        assertEquals(1, nextSubtitleIndex(-1, 2, -1))
        assertEquals(0, nextSubtitleIndex(1, 2, -1))
        assertEquals(-1, nextSubtitleIndex(0, 2, -1))
    }

    @Test fun noTracksStaysOff() {
        assertEquals(-1, nextSubtitleIndex(-1, 0, 1))
        assertEquals(-1, nextSubtitleIndex(-1, 0, -1))
    }
}
