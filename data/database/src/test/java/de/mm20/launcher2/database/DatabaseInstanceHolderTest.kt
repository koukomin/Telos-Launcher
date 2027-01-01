package de.mm20.launcher2.database

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

class DatabaseInstanceHolderTest {
    @Test fun concurrentInitializationBuildsAndReturnsOneInstance() {
        val holder = DatabaseInstanceHolder<Any>()
        val count = AtomicInteger()
        val ready = CountDownLatch(8)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val futures = (1..8).map {
                pool.submit<Any> {
                    ready.countDown()
                    check(start.await(5, TimeUnit.SECONDS))
                    holder.get {
                        count.incrementAndGet()
                        Thread.sleep(30)
                        Any()
                    }
                }
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            val instances = futures.map { it.get(5, TimeUnit.SECONDS) }
            assertEquals(1, count.get())
            assertTrue(instances.all { it === instances.first() })
        } finally {
            start.countDown()
            pool.shutdownNow()
        }
    }

    @Test fun failedCreationDoesNotPoisonLaterInitialization() {
        val holder = DatabaseInstanceHolder<Any>()
        try {
            holder.get { error("creation failed") }
            fail("Expected factory failure")
        } catch (_: IllegalStateException) {}
        val instance = holder.get { Any() }
        assertSame(instance, holder.get { error("already initialized") })
    }
}
