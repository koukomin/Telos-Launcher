package de.mm20.launcher2.ui.downloads

import de.mm20.launcher2.downloads.UploadResult
import de.mm20.launcher2.downloads.UploadService
import org.junit.Assert.*
import org.junit.Test

class UploadSelectionStateTest {
    private val firstResult = UploadResult(UploadService.FileIo, "first.txt", "https://example.com/first", 5)
    private val selected = UploadSelectionState<String>().selectFile("first").start().succeeded(firstResult)

    @Test fun changingFileOrServiceClearsThePreviousLink() {
        assertEquals(firstResult, selected.result)
        assertNull(selected.selectFile("second").result)
        assertNull(selected.selectService(UploadService.Catbox).result)
        assertEquals(firstResult, selected.selectService(UploadService.FileIo).result)
    }

    @Test fun nextAttemptClearsOldLinkAndCannotChangeSelectionInFlight() {
        val pending = selected.start()
        assertTrue(pending.busy)
        assertNull(pending.result)
        assertEquals(pending, pending.start())
        assertEquals(pending, pending.selectFile("second"))
        assertEquals(pending, pending.selectService(UploadService.Gofile))
        val failed = pending.failed("offline")
        assertFalse(failed.busy)
        assertNull(failed.result)
        assertEquals("offline", failed.error)
        assertNull(failed.selectFile("second").error)
    }

    @Test fun cannotStartWithoutAFile() {
        assertFalse(UploadSelectionState<String>().start().busy)
    }
}
