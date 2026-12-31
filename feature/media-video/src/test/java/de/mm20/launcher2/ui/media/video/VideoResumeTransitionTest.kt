package de.mm20.launcher2.ui.media.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoResumeTransitionTest {
    @Test fun skippingLeavesTheOutgoingVideoPartiallyWatched() {
        assertEquals(
            OutgoingVideoResume("first", 28_000, 60_000),
            outgoingVideoResume("first", "second", 28_000, VideoResumeDuration("first", 60_000), finished = false),
        )
    }

    @Test fun naturalAdvanceCompletesOnlyTheVideoThatEnded() {
        assertEquals(
            OutgoingVideoResume("second", 60_000, 60_000),
            outgoingVideoResume("second", "third", 59_800, VideoResumeDuration("second", 60_000), finished = true),
        )
        assertNull(outgoingVideoResume("second", "third", 59_800, VideoResumeDuration("first", 75_000), finished = true))
    }

    @Test fun seekingWithinTheSameVideoDoesNotRecordAPlaylistExit() {
        assertNull(outgoingVideoResume("first", "first", 16_000, VideoResumeDuration("first", 60_000), finished = false))
    }
}
