package de.mm20.launcher2.ui.settings.applock

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VirtualLockStateTest {
    @Test
    fun settingsRemainUnknownUntilFirstStoredValue() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val loaded = CompletableDeferred<Set<String>>()
            val state = virtualLockState(flow { emit(loaded.await()) }, scope, stopTimeoutMillis = 0)
            assertNull(state.value)
            val collector = launch { state.collect() }
            loaded.complete(setOf("contacts"))
            assertEquals(setOf("contacts"), withTimeout(5_000) { state.filterNotNull().first() })
            collector.cancelAndJoin()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun returningAfterUnsubscribeDoesNotReuseAnUnlockedSnapshot() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val source = MutableStateFlow(emptySet<String>())
            val state = virtualLockState(source, scope, stopTimeoutMillis = 0)
            val collector = launch { state.collect() }
            assertEquals(emptySet<String>(), withTimeout(5_000) { state.filterNotNull().first() })
            collector.cancelAndJoin()
            withTimeout(5_000) { while (state.value != null) yield() }
            source.value = setOf("calculator")
            assertNull(state.value)
            assertEquals(setOf("calculator"), withTimeout(5_000) { state.filterNotNull().first() })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun readFailureReturnsToUnknownInsteadOfUnlocked() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val fail = CompletableDeferred<Unit>()
            val state = virtualLockState(flow { emit(setOf("apps")); fail.await(); throw IOException() }, scope, 0)
            val collector = launch { state.collect() }
            assertEquals(setOf("apps"), withTimeout(5_000) { state.filterNotNull().first() })
            fail.complete(Unit)
            withTimeout(5_000) { while (state.value != null) yield() }
            assertNull(state.value)
            collector.cancelAndJoin()
        } finally {
            scope.cancel()
        }
    }
}
