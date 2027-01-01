package de.mm20.launcher2.downloads

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class DownloadJobSlotsTest {
    @Test fun cancellingJobKeepsSlotUntilItsNonCancellableCleanupCompletes() = runBlocking {
        val slots = DownloadJobSlots()
        val started = CompletableDeferred<Unit>()
        val cleaning = CompletableDeferred<Unit>()
        val allowCleanup = CompletableDeferred<Unit>()
        val old = launch {
            try {
                started.complete(Unit)
                awaitCancellation()
            } finally {
                withContext(NonCancellable) {
                    cleaning.complete(Unit)
                    allowCleanup.await()
                }
            }
        }
        try {
            assertTrue(slots.reserve("task", old))
            started.await()
            old.cancel()
            withTimeout(5_000) { cleaning.await() }
            assertFalse(old.isActive) // the old implementation would start another writer now
            assertFalse(old.isCompleted)
            val replacement = Job()
            try {
                assertTrue(slots.hasJobs())
                assertFalse(slots.reserve("task", replacement))
                assertSame(old, slots["task"])
                allowCleanup.complete(Unit)
                withTimeout(5_000) { old.join() }
                assertTrue(slots.release("task", old))
                assertTrue(slots.reserve("task", replacement))
                assertFalse(slots.release("task", old))
                assertSame(replacement, slots["task"])
            } finally { replacement.cancel() }
        } finally {
            allowCleanup.complete(Unit)
            old.cancel()
        }
    }

    @Test fun removalBlocksAnyReplacementEvenAfterTheOldJobEnds() {
        val slots = DownloadJobSlots()
        val old = Job()
        val replacement = Job()
        try {
            assertTrue(slots.reserve("task", old))
            assertTrue(slots.beginRemoval("task"))
            assertFalse(slots.beginRemoval("task"))
            old.complete()
            assertTrue(slots.release("task", old))
            assertFalse(slots.hasJobs())
            assertTrue(slots.isRemoving("task"))
            assertFalse(slots.reserve("task", replacement))
            slots.finishRemoval("task")
            assertFalse(slots.isRemoving("task"))
            assertTrue(slots.reserve("task", replacement))
        } finally { old.cancel(); replacement.cancel() }
    }

    @Test fun aReservedLazyJobCannotBeStartedTwice() = runBlocking {
        val slots = DownloadJobSlots()
        val lazyJob = launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { }
        val replacement = Job()
        try {
            assertTrue(slots.reserve("task", lazyJob))
            assertFalse(lazyJob.isActive)
            assertFalse(slots.reserve("task", replacement))
            lazyJob.start()
            lazyJob.join()
            assertTrue(slots.release("task", lazyJob))
            assertFalse(slots.hasJobs())
        } finally { lazyJob.cancel(); replacement.cancel() }
    }
}
