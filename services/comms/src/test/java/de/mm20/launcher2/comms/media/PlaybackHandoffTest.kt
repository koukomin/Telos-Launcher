package de.mm20.launcher2.comms.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackHandoffTest {
    private val handoff = PlaybackHandoff()

    @Test fun failedStartupAndEarlierUnrelatedFocusLossDoNotResumeAudio() {
        handoff.focusLost("radio")
        handoff.request(1, setOf("music"))
        handoff.focusLost("music")
        assertNull(handoff.finish(1, 100))
        handoff.request(2, emptySet())
        assertEquals(emptySet<String>(), handoff.confirm(2, emptySet(), 100))
        assertNull(handoff.finish(2, 101))
    }

    @Test fun onlyTheMatchingStartedVideoResumesItsInterruptedAudio() {
        handoff.request(1, setOf("radio"))
        handoff.focusLost("radio")
        assertEquals(emptySet<String>(), handoff.confirm(1, emptySet(), 100))
        assertEquals("radio", handoff.waiting(101))
        assertNull(handoff.finish(2, 102))
        assertEquals("radio", handoff.finish(1, 103))
        assertNull(handoff.finish(1, 104))
    }

    @Test fun oldEventsCannotStopOrReplaceANewerVideo() {
        handoff.request(1, setOf("music"))
        handoff.confirm(1, setOf("music"), 100)
        handoff.request(2, setOf("radio"))
        assertNull(handoff.finish(1, 101))
        handoff.request(1, setOf("music"))
        assertEquals(setOf("radio"), handoff.confirm(2, setOf("radio"), 102))
        assertEquals("radio", handoff.finish(2, 103))
    }

    @Test fun deliberatePauseAndAnotherPlayerTakingOverCancelResume() {
        handoff.request(1, setOf("radio"))
        handoff.cancelAudio("radio")
        assertEquals(emptySet<String>(), handoff.confirm(1, setOf("radio"), 100))
        assertNull(handoff.finish(1, 101))
        handoff.request(2, setOf("radio"))
        handoff.confirm(2, setOf("radio"), 102)
        handoff.audioTookOver()
        assertNull(handoff.finish(2, 103))
        handoff.request(3, setOf("music"))
        handoff.confirm(3, setOf("music"), 104)
        handoff.abandon(3)
        assertNull(handoff.finish(3, 105))
    }

    @Test fun anExitReceivedBeforeTheDeferredRequestCannotReopenIt() {
        assertNull(handoff.finish(1, 99))
        handoff.request(1, setOf("radio"))
        assertEquals(emptySet<String>(), handoff.confirm(1, setOf("radio"), 100))
    }

    @Test fun resumeEligibilityExpiresAndIsNotRecreatedByRepeatedPlayingEvents() {
        handoff.request(1, setOf("radio"))
        assertEquals(setOf("radio"), handoff.confirm(1, setOf("radio"), 100))
        assertEquals(emptySet<String>(), handoff.confirm(1, setOf("radio"), 1_000_000))
        assertNull(handoff.finish(1, 1_800_100))
    }
}
