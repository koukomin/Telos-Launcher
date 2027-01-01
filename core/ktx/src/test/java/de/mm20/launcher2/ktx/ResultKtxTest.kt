package de.mm20.launcher2.ktx

import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultKtxTest {
    @Test fun orRunCatchingKeepsSuccessAndRetriesFailure() {
        assertEquals(1, Result.success(1).orRunCatching { 2 }.getOrNull())
        assertEquals(2, Result.failure<Int>(RuntimeException()).orRunCatching { 2 }.getOrNull())
        assertTrue(
            Result.failure<Int>(RuntimeException())
                .orRunCatching { throw IllegalStateException() }.isFailure,
        )
    }

    @Test(expected = CancellationException::class)
    fun orRunCatchingDoesNotSwallowCancellation() {
        Result.failure<Int>(RuntimeException())
            .orRunCatching { throw CancellationException() }
    }
}
