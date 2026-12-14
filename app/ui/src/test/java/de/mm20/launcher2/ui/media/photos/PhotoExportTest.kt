package de.mm20.launcher2.ui.media.photos

import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoExportTest {
    @Test fun failedEncodeDiscardsThePartialImageWithoutPublishing() {
        var discarded = false
        assertFalse(completePhotoExport(
            writeJpeg = { false },
            publish = { error("A failed encode must not be published") },
            discard = { discarded = true },
        ))
        assertTrue(discarded)
    }

    @Test fun outputCloseFailureAndPublicationFailureBothDiscardTheExport() {
        var discardCount = 0
        assertFalse(completePhotoExport(
            writeJpeg = { throw IOException("simulated close failure") },
            discard = { discardCount++ },
        ))
        assertFalse(completePhotoExport(
            writeJpeg = { true },
            publish = { false },
            discard = { discardCount++ },
        ))
        assertEquals(2, discardCount)
    }

    @Test fun cancellingWhilePendingDiscardsTheExportAndPreservesCancellation() {
        var discarded = false
        assertThrows(CancellationException::class.java) {
            completePhotoExport(
                writeJpeg = { true },
                publish = { throw CancellationException() },
                discard = { discarded = true },
            )
        }
        assertTrue(discarded)
    }

    @Test fun completedExportKeepsTheCopy() {
        var discarded = false
        assertTrue(completePhotoExport(
            writeJpeg = { true },
            publish = { true },
            discard = { discarded = true },
        ))
        assertFalse(discarded)
    }
}
