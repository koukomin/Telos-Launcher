package de.mm20.launcher2.ui.network

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NetworkPollingTest {
    @Test fun pollingStopsAndRestartsWithLifecycle() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = registry
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val calls = AtomicInteger()
        val resumed = AtomicBoolean()
        val initialCalls = CountDownLatch(2)
        val resumedCall = CountDownLatch(1)
        try {
            instrumentation.runOnMainSync {
                owner.registry.currentState = Lifecycle.State.CREATED
                scope.launch {
                    pollWhileStarted(owner.lifecycle, 50L) {
                        calls.incrementAndGet()
                        initialCalls.countDown()
                        if (resumed.get()) resumedCall.countDown()
                    }
                }
                owner.registry.currentState = Lifecycle.State.STARTED
            }
            assertTrue(initialCalls.await(5, TimeUnit.SECONDS))
            instrumentation.runOnMainSync { owner.registry.currentState = Lifecycle.State.CREATED }
            val stoppedAt = calls.get()
            Thread.sleep(200)
            assertEquals(stoppedAt, calls.get())
            instrumentation.runOnMainSync {
                resumed.set(true)
                owner.registry.currentState = Lifecycle.State.STARTED
            }
            assertTrue(resumedCall.await(5, TimeUnit.SECONDS))
        } finally {
            instrumentation.runOnMainSync {
                owner.registry.currentState = Lifecycle.State.DESTROYED
                scope.cancel()
            }
        }
    }
}
