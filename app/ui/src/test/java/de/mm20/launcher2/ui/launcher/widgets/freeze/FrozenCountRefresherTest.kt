package de.mm20.launcher2.ui.launcher.widgets.freeze

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrozenCountRefresherTest {
    @Test fun countsOnlyFrozenCandidatesOffTheCallingThread() = runBlocking {
        val caller = Thread.currentThread()
        val result = CompletableDeferred<Int>()
        val counter = FrozenCountRefresher(this, Dispatchers.IO) {
            assertFalse("package queries must not run on the caller thread", Thread.currentThread() === caller)
            it != "active"
        }

        counter.refresh(setOf("frozen", "disabled", "active")) { result.complete(it) }

        assertEquals(2, withTimeout(5_000) { result.await() })
    }

    @Test fun aLateOldCountCannotReplaceTheNewestCount() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val newest = CompletableDeferred<Int>()
        val published = mutableListOf<Int>()
        val counter = FrozenCountRefresher(this, Dispatchers.IO) {
            if (it == "old") {
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                true
            } else false
        }

        try {
            val old = counter.refresh(setOf("old")) { published += it }
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                assertTrue("old query did not start", entered.await(5, TimeUnit.SECONDS))
            }
            counter.refresh(setOf("new")) {
                published += it
                newest.complete(it)
            }
            assertEquals(0, withTimeout(5_000) { newest.await() })
            release.countDown()
            withTimeout(5_000) { old.join() }
        } finally {
            release.countDown()
        }
        assertEquals(listOf(0), published)
    }

    @Test fun emptyCandidatesPublishZero() = runBlocking {
        val result = CompletableDeferred<Int>()
        val counter = FrozenCountRefresher(this, Dispatchers.IO) { error("unexpected query") }
        counter.refresh(emptySet()) { result.complete(it) }
        assertEquals(0, withTimeout(5_000) { result.await() })
    }
}
