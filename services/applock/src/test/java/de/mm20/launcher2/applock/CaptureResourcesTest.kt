package de.mm20.launcher2.applock

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureResourcesTest {
    @Test
    fun `late camera and session are closed after timeout`() {
        val closed = mutableListOf<String>()
        val resources = CaptureResources<String, String>({ closed.add("device:$it") }, { closed.add("session:$it") })
        assertTrue(resources.finish())
        assertFalse(resources.attachDevice("late"))
        assertFalse(resources.attachSession("late"))
        assertEquals(listOf("device:late", "session:late"), closed)
        assertFalse(resources.finish())
    }

    @Test
    fun `finish closes both resources even if session close fails`() {
        val closed = mutableListOf<String>()
        val resources = CaptureResources<String, String>({ closed.add(it) }, { throw IllegalStateException() })
        assertTrue(resources.attachDevice("camera"))
        assertTrue(resources.attachSession("session"))
        assertTrue(resources.finish())
        assertEquals(listOf("camera"), closed)
    }

    @Test
    fun `timeout racing a camera callback closes the camera`() {
        repeat(100) {
            val gate = CountDownLatch(1)
            val closed = AtomicInteger(0)
            val resources = CaptureResources<Any, Any>({ closed.incrementAndGet() }, {})
            val callback = Thread { gate.await(); resources.attachDevice(Any()) }
            val timeout = Thread { gate.await(); resources.finish() }
            callback.start()
            timeout.start()
            gate.countDown()
            callback.join()
            timeout.join()
            assertEquals(1, closed.get())
        }
    }
}
