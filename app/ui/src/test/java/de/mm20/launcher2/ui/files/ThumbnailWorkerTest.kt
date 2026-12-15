package de.mm20.launcher2.ui.files

import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailWorkerTest {
    @Test fun completesAndStopsItsWorker() {
        val thread = AtomicReference<Thread>()
        val result = runThumbnailWorker(5, TimeUnit.SECONDS) {
            thread.set(Thread.currentThread())
            "thumbnail"
        }
        assertEquals("thumbnail", result)
        thread.get().join(5_000)
        assertFalse(thread.get().isAlive)
    }

    @Test fun timeoutInterruptsTheWorker() {
        val entered = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val error = runCatching {
            runThumbnailWorker(1, TimeUnit.SECONDS) {
                entered.countDown()
                try {
                    Thread.sleep(60_000)
                } finally {
                    finished.countDown()
                }
            }
        }.exceptionOrNull()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        assertTrue(error is TimeoutException)
        assertTrue(finished.await(5, TimeUnit.SECONDS))
    }

    @Test fun failedWorkAlsoStopsItsWorker() {
        val thread = AtomicReference<Thread>()
        val error = runCatching {
            runThumbnailWorker(5, TimeUnit.SECONDS) {
                thread.set(Thread.currentThread())
                error("decode failed")
            }
        }.exceptionOrNull()
        assertTrue(error is ExecutionException)
        thread.get().join(5_000)
        assertFalse(thread.get().isAlive)
    }
}
