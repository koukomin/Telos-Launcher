package de.mm20.launcher2.ui.downloads

import de.mm20.launcher2.downloads.UploadResult
import de.mm20.launcher2.downloads.UploadService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class UploadControllerTest {
    @Test fun pendingUploadAndItsLinkSurviveNewObservers() = runBlocking {
        val completion = CompletableDeferred<Result<UploadResult>>()
        val sent = mutableListOf<Pair<String, UploadService>>()
        val controller = UploadController<String>(this) { file, service ->
            sent += file to service
            completion.await()
        }
        controller.selectFile("file-a")
        controller.selectService(UploadService.Catbox)
        controller.start()
        controller.start()
        controller.selectFile("file-b")
        yield()
        assertTrue(controller.state.value.busy)
        assertEquals(listOf("file-a" to UploadService.Catbox), sent)

        val link = UploadResult(UploadService.Catbox, "a.txt", "https://example.com/a", 1)
        completion.complete(Result.success(link))
        yield()
        assertFalse(controller.state.value.busy)
        assertEquals(link, controller.state.value.result)
        // A sheet opened after completion reads the same retained state.
        assertEquals("file-a", controller.state.value.file)
        assertEquals(link, controller.state.value.result)
    }

    @Test fun unexpectedFailureUnlocksTheSelection() = runBlocking {
        val controller = UploadController<String>(this) { _, _ -> throw IllegalStateException("offline") }
        controller.selectFile("file")
        controller.start()
        yield()
        assertFalse(controller.state.value.busy)
        assertEquals("offline", controller.state.value.error)
        controller.selectFile("new-file")
        assertEquals("new-file", controller.state.value.file)
    }
}
