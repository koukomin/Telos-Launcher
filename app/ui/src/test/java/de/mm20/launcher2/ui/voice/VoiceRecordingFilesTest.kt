package de.mm20.launcher2.ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceRecordingFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun recordingsInTheSameSecondUseDifferentPathsEvenAfterFailedStarts() {
        val stamp = "20261214_093000"
        val first = reserveVoiceRecording(folder.root, stamp, "m4a").apply { writeText("original") }
        val second = reserveVoiceRecording(folder.root, stamp, "m4a")
        val third = reserveVoiceRecording(folder.root, stamp, "m4a")
        assertNotEquals(first, second)
        assertNotEquals(second, third)
        assertTrue(second.exists())
        assertNull(finishVoiceRecording(second, keep = true, stopped = false))
        assertEquals("original", first.readText())
        assertTrue(third.exists())
    }

    @Test fun aFailedStopDiscardsEvenLargePartialOutput() {
        val partial = folder.newFile("partial.ogg").apply { writeBytes(ByteArray(2048)) }
        assertNull(finishVoiceRecording(partial, keep = true, stopped = false))
        assertFalse(partial.exists())
    }

    @Test fun onlyACompletedRecordingThatTheUserKeepsRemains() {
        val finished = folder.newFile("finished.ogg").apply { writeBytes(ByteArray(2048)) }
        val discarded = folder.newFile("discarded.ogg").apply { writeBytes(ByteArray(2048)) }
        val tooShort = folder.newFile("too-short.ogg").apply { writeBytes(ByteArray(128)) }
        assertEquals(finished, finishVoiceRecording(finished, keep = true, stopped = true))
        assertTrue(finished.exists())
        assertNull(finishVoiceRecording(discarded, keep = false, stopped = true))
        assertFalse(discarded.exists())
        assertNull(finishVoiceRecording(tooShort, keep = true, stopped = true))
        assertFalse(tooShort.exists())
    }
}
