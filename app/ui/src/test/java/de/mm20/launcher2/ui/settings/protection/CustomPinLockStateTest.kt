package de.mm20.launcher2.ui.settings.protection

import de.mm20.launcher2.preferences.SettingsLockMethod
import de.mm20.launcher2.preferences.protection.CustomPinState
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

class CustomPinLockStateTest {
    private val unlocked = CustomPinState(false, SettingsLockMethod.DeviceCredential, false, null)
    private val locked = unlocked.copy(settingsLocked = true)

    @Test
    fun `state remains unknown until settings load`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val loaded = CompletableDeferred<CustomPinState>()
            val state = customPinLockState(flow { emit(loaded.await()) }, scope, 0)
            assertNull(state.value)
            val collector = launch { state.collect() }
            loaded.complete(locked)
            assertEquals(locked, withTimeout(5_000) { state.filterNotNull().first() })
            collector.cancelAndJoin()
        } finally { scope.cancel() }
    }

    @Test
    fun `a read failure clears the previous unlocked state`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val fail = CompletableDeferred<Unit>()
            val state = customPinLockState(flow { emit(unlocked); fail.await(); throw IOException() }, scope, 0)
            val collector = launch { state.collect() }
            assertEquals(unlocked, withTimeout(5_000) { state.filterNotNull().first() })
            fail.complete(Unit)
            withTimeout(5_000) { while (state.value != null) yield() }
            assertNull(state.value)
            collector.cancelAndJoin()
        } finally { scope.cancel() }
    }

    @Test
    fun `resubscribing does not reuse a previous unlocked state`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val source = MutableStateFlow(unlocked)
            val state = customPinLockState(source, scope, 0)
            val collector = launch { state.collect() }
            assertEquals(unlocked, withTimeout(5_000) { state.filterNotNull().first() })
            collector.cancelAndJoin()
            withTimeout(5_000) { while (state.value != null) yield() }
            source.value = locked
            assertNull(state.value)
            assertEquals(locked, withTimeout(5_000) { state.filterNotNull().first() })
        } finally { scope.cancel() }
    }
}
