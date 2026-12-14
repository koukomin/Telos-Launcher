package de.mm20.launcher2.comms.media

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

class LatestMusicSnapshotWriterTest {
    @Test fun queuedSnapshotsCoalesceAndANewerWriteFollowsAnActiveOne() {
        val tasks = ArrayDeque<Runnable>()
        val writes = mutableListOf<Int>()
        lateinit var writer: LatestMusicSnapshotWriter<Int>
        writer = LatestMusicSnapshotWriter(Executor { tasks.addLast(it) }, { value ->
            writes.add(value)
            if (value == 3) writer.submit(4)
        }, { throw AssertionError(it) })
        writer.submit(1)
        writer.submit(2)
        writer.submit(3)
        assertEquals(1, tasks.size)
        tasks.removeFirst().run()
        assertEquals(listOf(3, 4), writes)
        assertEquals(0, tasks.size)
    }

    @Test fun aFailedWriteDoesNotPreventTheLatestQueuedWrite() {
        val tasks = ArrayDeque<Runnable>()
        val writes = mutableListOf<Int>()
        val failures = mutableListOf<String?>()
        lateinit var writer: LatestMusicSnapshotWriter<Int>
        writer = LatestMusicSnapshotWriter(Executor { tasks.addLast(it) }, { value ->
            if (value == 1) { writer.submit(2); throw IOException("disk full") }
            writes.add(value)
        }, { failures.add(it.message) })
        writer.submit(1)
        tasks.removeFirst().run()
        assertEquals(listOf("disk full"), failures)
        assertEquals(listOf(2), writes)
    }

    @Test fun executorRejectionDoesNotPermanentlyBlockLaterSnapshots() {
        var reject = true
        val failures = mutableListOf<String?>()
        val writes = mutableListOf<Int>()
        val writer = LatestMusicSnapshotWriter<Int>(Executor { task ->
            if (reject) { reject = false; throw RejectedExecutionException("unavailable") }
            task.run()
        }, { writes.add(it) }, { failures.add(it.message) })
        writer.submit(1)
        writer.submit(2)
        assertEquals(listOf("unavailable"), failures)
        assertEquals(listOf(2), writes)
    }

    @Test fun barrierRunsAfterAnAlreadyQueuedSnapshotAndItsNewerReplacement() {
        val tasks = ArrayDeque<Runnable>()
        val events = mutableListOf<String>()
        val executor = Executor { tasks.addLast(it) }
        val writer = LatestMusicSnapshotWriter(executor, { value: Int -> events.add("write-$value") }, { throw AssertionError(it) })
        writer.submit(1)
        executor.execute { events.add("barrier") }
        writer.submit(2)
        while (tasks.isNotEmpty()) tasks.removeFirst().run()
        assertEquals(listOf("write-2", "barrier"), events)
    }
}
