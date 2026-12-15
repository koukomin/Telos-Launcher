package de.mm20.launcher2.ui.common

import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageExportTest {
    @Test fun failedEncodeDiscardsThePartialImageWithoutPublishing() {
        var discarded = false
        assertFalse(completeImageExport(
            encode = { false },
            publish = { error("A failed encode must not be published") },
            discard = { discarded = true },
        ))
        assertTrue(discarded)
    }

    @Test fun outputCloseFailureAndPublicationFailureBothDiscardTheExport() {
        var discardCount = 0
        assertFalse(completeImageExport(
            encode = { throw IOException("simulated close failure") },
            discard = { discardCount++ },
        ))
        assertFalse(completeImageExport(
            encode = { true },
            publish = { false },
            discard = { discardCount++ },
        ))
        assertEquals(2, discardCount)
    }

    @Test fun cancellingWhilePendingDiscardsTheExportAndPreservesCancellation() {
        var discarded = false
        assertThrows(CancellationException::class.java) {
            completeImageExport(
                encode = { true },
                publish = { throw CancellationException() },
                discard = { discarded = true },
            )
        }
        assertTrue(discarded)
    }

    @Test fun completedExportKeepsTheCopy() {
        var discarded = false
        assertTrue(completeImageExport(
            encode = { true },
            publish = { true },
            discard = { discarded = true },
        ))
        assertFalse(discarded)
    }
}
