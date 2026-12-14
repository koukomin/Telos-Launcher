package de.mm20.launcher2.ui.comms

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import de.mm20.launcher2.comms.repository.AmbiguousCallHistoryNumberException
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class ClearCallHistoryResultTest {
    @Test
    fun `success is returned only after the delete completes`() = runBlocking {
        var deleted = false
        val result = clearCallHistoryResult { deleted = true }
        assertEquals(true, deleted)
        assertEquals(ClearCallHistoryState.Done, result)
    }

    @Test
    fun `permission failures are not reported as success`() = runBlocking {
        assertEquals(ClearCallHistoryState.Failed, clearCallHistoryResult { throw SecurityException() })
    }

    @Test
    fun `ambiguous numbers get a distinct result`() = runBlocking {
        assertEquals(ClearCallHistoryState.Ambiguous, clearCallHistoryResult { throw AmbiguousCallHistoryNumberException() })
    }

    @Test
    fun `cancellation propagates`() = runBlocking {
        try {
            clearCallHistoryResult { throw CancellationException() }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            // Expected.
        }
    }
}
