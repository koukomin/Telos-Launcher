package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Test

class MusicPlayOccurrenceTest {
    @Test fun aPausedTrackIsCountedOnlyWhenItStartsAndNotWhenItResumes() {
        val occurrence = MusicPlayOccurrence()
        assertFalse(occurrence.shouldRecord(transitioned = true, playing = false, validId = true))
        assertTrue(occurrence.shouldRecord(transitioned = false, playing = true, validId = true))
        assertFalse(occurrence.shouldRecord(transitioned = false, playing = false, validId = true))
        assertFalse(occurrence.shouldRecord(transitioned = false, playing = true, validId = true))
    }

    @Test fun aNewOrRepeatedItemIsCountedOnceWhenPlaying() {
        val occurrence = MusicPlayOccurrence()
        assertTrue(occurrence.shouldRecord(transitioned = true, playing = true, validId = true))
        assertFalse(occurrence.shouldRecord(transitioned = false, playing = true, validId = true))
        assertTrue(occurrence.shouldRecord(transitioned = true, playing = true, validId = true))
        assertFalse(occurrence.shouldRecord(transitioned = true, playing = false, validId = true))
        assertTrue(occurrence.shouldRecord(transitioned = false, playing = true, validId = true))
    }

    @Test fun missingIdentifiersDoNotConsumeTheOccurrence() {
        val occurrence = MusicPlayOccurrence()
        assertFalse(occurrence.shouldRecord(transitioned = true, playing = true, validId = false))
        assertTrue(occurrence.shouldRecord(transitioned = false, playing = true, validId = true))
    }
}
