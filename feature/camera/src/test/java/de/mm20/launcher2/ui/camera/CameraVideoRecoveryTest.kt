package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.CameraVideoRecoveryStore
import de.mm20.launcher2.services.camera.publishCreativeVideo

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CameraVideoRecoveryTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun failedPublicationCanBeSavedAndFailedSaveKeepsTheRecovery() {
        val cache = temporary.newFolder("cache")
        val store = CameraVideoRecoveryStore(File(temporary.root, "recovery"), cache)
        val source = File(cache, "telos-video-capture-a.mp4").apply { writeText("original") }
        val processed = File(cache, "telos-video-export-a.mp4").apply { writeText("processed") }
        val result = publishCreativeVideo(source, processed, { false },
            publish = { throw IOException("media store failed") }, recover = { store.retain(it) })
        assertTrue(result!!.isFailure)
        val recovery = store.entries().single()
        assertEquals("processed", recovery.readText())
        assertFalse(source.exists())
        assertNotNull(runCatching { store.save(recovery) { throw IOException("destination failed") } }.exceptionOrNull())
        assertTrue(recovery.exists())
        val destination = ByteArrayOutputStream()
        store.save(recovery) { destination }
        assertArrayEquals("processed".toByteArray(), destination.toByteArray())
        assertTrue(store.entries().isEmpty())
    }

    @Test fun failedRecoveryNeverDeletesEitherCopy() {
        val cache = temporary.newFolder("cache")
        val source = File(cache, "telos-video-capture-a.mp4").apply { writeText("original") }
        val processed = File(cache, "telos-video-export-a.mp4").apply { writeText("processed") }
        val result = publishCreativeVideo(source, processed, { false },
            publish = { throw IOException("media store failed") }, recover = { throw IOException("recovery failed") })
        assertTrue(result!!.isFailure)
        assertTrue(source.exists())
        assertTrue(processed.exists())
    }

    @Test fun failedRenameStillOffersTheRecordingForThisProcess() {
        val cache = temporary.newFolder("cache")
        val durable = File(temporary.root, "recovery")
        val source = File(cache, "telos-video-capture-a.mp4").apply { writeText("original") }
        val processed = File(cache, "telos-video-export-a.mp4").apply { writeText("processed") }
        val store = CameraVideoRecoveryStore(durable, cache) { _, _ -> false }
        assertEquals(processed, store.retain(listOf(processed, source)))
        val nextStore = CameraVideoRecoveryStore(durable, cache)
        assertEquals(processed, nextStore.entries().single())
        val destination = ByteArrayOutputStream()
        nextStore.save(processed) { destination }
        assertEquals("processed", destination.toString())
        assertTrue(source.exists())
        assertTrue(nextStore.entries().isEmpty())
    }

    @Test fun publicationAndExplicitCancellationCleanUpStaging() {
        val cache = temporary.newFolder("cache")
        fun file(name: String) = File(cache, name).apply { writeText("video") }
        val source = file("telos-video-capture-a.mp4")
        val processed = file("telos-video-export-a.mp4")
        val result = publishCreativeVideo(source, processed, { false }, publish = { "saved" }, recover = { error("not used") })
        assertEquals("saved", result!!.getOrThrow())
        assertFalse(source.exists())
        assertFalse(processed.exists())
        val cancelledSource = file("telos-video-capture-b.mp4")
        val cancelledOutput = file("telos-video-export-b.mp4")
        assertNull(publishCreativeVideo(cancelledSource, cancelledOutput, { true },
            publish = { error("must not publish") }, recover = { error("must not retain") }))
        assertFalse(cancelledSource.exists())
        assertFalse(cancelledOutput.exists())
    }

    @Test fun recoveryCannotExportOrDeleteOtherFiles() {
        val cache = temporary.newFolder("cache")
        val durable = temporary.newFolder("recovery")
        val store = CameraVideoRecoveryStore(durable, cache)
        val unrelated = File(durable, "private.mp4").apply { writeText("private") }
        val outside = File(temporary.root, "telos-video-recovery-outside.mp4").apply { writeText("outside") }
        assertFalse(store.delete(unrelated))
        assertFalse(store.delete(outside))
        assertTrue(runCatching { store.save(outside) { ByteArrayOutputStream() } }.isFailure)
        assertTrue(unrelated.exists())
        assertTrue(outside.exists())
    }
}
