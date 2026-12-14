package de.mm20.launcher2.comms.radio

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RadioRecordingFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun aSecondRecordingWithTheSameNameDoesNotReplaceTheFirst() {
        val capture = folder.newFile("source.part").apply { writeText("new recording") }
        val directory = folder.newFolder()
        val previous = File(directory, "Station.mp3").apply { writeText("existing recording") }
        val name = saveLegacyRadioRecording(capture, directory, previous.name)
        assertEquals("existing recording", previous.readText())
        assertEquals("new recording", File(directory, name).readText())
        assertTrue(capture.exists())
    }

    @Test fun aCopyFailureDoesNotLeaveAnEmptyRecording() {
        val directory = folder.newFolder()
        assertThrows(IOException::class.java) {
            saveLegacyRadioRecording(File(folder.root, "missing.part"), directory, "Station.mp3")
        }
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    @Test fun publicationFailureDropsTheDestinationButKeepsTheCapture() {
        val capture = folder.newFile("source.part").apply { writeText("recoverable audio") }
        val pending = folder.newFile("pending.mp3")
        assertThrows(IOException::class.java) {
            writeRadioRecording(
                copy = { capture.copyTo(pending, overwrite = true) },
                publish = { false },
                discard = { pending.delete() },
            )
        }
        assertFalse(pending.exists())
        assertEquals("recoverable audio", capture.readText())
    }
}
