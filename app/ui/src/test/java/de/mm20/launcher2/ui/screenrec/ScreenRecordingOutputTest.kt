package de.mm20.launcher2.ui.screenrec

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenRecordingOutputTest {
    @Test fun aFailedStopNeverPublishesAPartialRecording() {
        val actions = mutableListOf<String>()
        assertFalse(finalizeScreenRecordingOutput(
            finalized = false,
            publish = { actions += "publish"; true },
            discard = { actions += "discard" },
        ))
        assertEquals(listOf("discard"), actions)
    }

    @Test fun aProviderThatRefusesPublicationDoesNotLeaveAPendingRecording() {
        val actions = mutableListOf<String>()
        assertFalse(finalizeScreenRecordingOutput(
            finalized = true,
            publish = { actions += "publish"; false },
            discard = { actions += "discard" },
        ))
        assertFalse(finalizeScreenRecordingOutput(
            finalized = true,
            publish = { actions += "publish"; throw IOException("Provider error") },
            discard = { actions += "discard" },
        ))
        assertEquals(listOf("publish", "discard", "publish", "discard"), actions)
    }

    @Test fun aPublishedRecordingIsKept() {
        var discarded = false
        assertTrue(finalizeScreenRecordingOutput(
            finalized = true,
            publish = { true },
            discard = { discarded = true },
        ))
        assertFalse(discarded)
    }
}
