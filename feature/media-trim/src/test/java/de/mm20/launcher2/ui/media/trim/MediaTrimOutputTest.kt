package de.mm20.launcher2.ui.media.trim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CancellationException

class MediaTrimOutputTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun nonemptyClipIsPublishedOnlyAfterSuccessfulStop() {
        val file = folder.newFile().apply { writeText("clip") }
        val events = mutableListOf<String>()
        val output = MediaTrimOutput(file)
        output.claim()
        output.markStarted()

        assertEquals(file, output.finish(1) { events.add("stop") })
        output.cleanup(
            stop = { events.add("unexpected second stop") },
            release = { events.add("release") },
        )

        assertEquals(listOf("stop", "release"), events)
        assertTrue(file.exists())
    }

    @Test fun stopFailurePropagatesAndPartialFileIsRemovedAfterRelease() {
        val file = folder.newFile().apply { writeText("partial") }
        val events = mutableListOf<String>()
        val output = MediaTrimOutput(file)
        val failure = IllegalStateException("muxer stop failed")
        output.claim()
        output.markStarted()

        val result = runCatching {
            output.finish(1) { events.add("stop"); throw failure }
        }
        assertSame(failure, result.exceptionOrNull())

        output.cleanup(
            stop = { events.add("unexpected second stop") },
            release = {
                assertTrue(file.exists())
                events.add("release")
            },
        )
        assertEquals(listOf("stop", "release"), events)
        assertFalse(file.exists())
    }

    @Test fun noSamplesStillStopsReleasesAndRemovesOutput() {
        val file = folder.newFile()
        val events = mutableListOf<String>()
        val output = MediaTrimOutput(file)
        output.claim()
        output.markStarted()

        assertNull(output.finish(0) { events.add("unexpected finalization") })
        output.cleanup(
            stop = { events.add("stop") },
            release = {
                assertTrue(file.exists())
                events.add("release")
            },
        )
        assertEquals(listOf("stop", "release"), events)
        assertFalse(file.exists())
    }

    @Test fun partiallyCreatedMuxerFileIsRemovedEvenIfStartNeverSucceeded() {
        val file = folder.newFile()
        val events = mutableListOf<String>()
        val output = MediaTrimOutput(file)
        output.claim()

        output.cleanup(
            stop = { events.add("unexpected stop") },
            release = {
                assertTrue(file.exists())
                events.add("release")
            },
        )
        assertEquals(listOf("release"), events)
        assertFalse(file.exists())
    }

    @Test fun cancellationDuringFinalizationIsNotACompletedClip() {
        val file = folder.newFile().apply { writeText("partial") }
        val events = mutableListOf<String>()
        val output = MediaTrimOutput(file)
        val cancellation = CancellationException("cancelled")
        output.claim()
        output.markStarted()

        val result = runCatching {
            output.finish(2) { events.add("stop"); throw cancellation }
        }
        assertSame(cancellation, result.exceptionOrNull())

        output.cleanup(
            stop = { events.add("unexpected second stop") },
            release = { events.add("release") },
        )
        assertEquals(listOf("stop", "release"), events)
        assertFalse(file.exists())
    }

    @Test fun cleanupOnWriteFailureStillReleasesAndRemovesFileWhenStopThrows() {
        val file = folder.newFile()
        val events = mutableListOf<String>()
        val output = MediaTrimOutput(file)
        output.claim()
        output.markStarted()

        output.cleanup(
            stop = { events.add("stop"); error("stop failed") },
            release = {
                assertTrue(file.exists())
                events.add("release")
            },
        )
        assertEquals(listOf("stop", "release"), events)
        assertFalse(file.exists())
    }

    @Test fun failedInputBeforeMuxerCreationDoesNotDeleteUnclaimedFile() {
        val file = folder.newFile().apply { writeText("preexisting") }
        val output = MediaTrimOutput(file)
        val events = mutableListOf<String>()

        output.cleanup(
            stop = { events.add("unexpected stop") },
            release = { events.add("release") },
        )

        assertEquals(listOf("release"), events)
        assertEquals("preexisting", file.readText())
    }
}
