package de.mm20.launcher2.ui.settings.protection

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomPinVerificationTest {
    @Test
    fun `correct PIN succeeds without a delay`() = runBlocking {
        var delayed = false
        val result = verifyPinSafely({ true }, { delayed = true })
        assertEquals(PinVerificationResult.Verified, result)
        assertFalse(delayed)
    }

    @Test
    fun `wrong PIN waits before reporting rejection`() = runBlocking {
        var delayed = false
        val result = verifyPinSafely({ false }, { delayed = true })
        assertEquals(PinVerificationResult.WrongPin, result)
        assertTrue(delayed)
    }

    @Test
    fun `storage failure reports an error instead of allowing access`() = runBlocking {
        val result = verifyPinSafely({ throw IllegalStateException("read failed") }, {})
        assertEquals(PinVerificationResult.Failed, result)
    }

    @Test
    fun `cancellation propagates without allowing access`() = runBlocking {
        var cancelled = false
        try {
            verifyPinSafely({ throw CancellationException("cancelled") }, {})
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }
}
