package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LyricsCacheWriterTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun concurrentWritesPublishOneCompleteEntry() {
        val directory = temporary.newFolder()
        val destination = directory.resolve("lyrics.json")
        val barrier = CyclicBarrier(2)
        val executor = Executors.newFixedThreadPool(2)
        try {
            fun writer(text: String) = Callable {
                LyricsCacheWriter.writeAtomically(destination) { file ->
                    file.writeText(text)
                    barrier.await(5, TimeUnit.SECONDS)
                    file.appendText(text)
                }
            }
            val first = executor.submit(writer("alpha"))
            val second = executor.submit(writer("beta"))
            assertTrue(first.get(10, TimeUnit.SECONDS))
            assertTrue(second.get(10, TimeUnit.SECONDS))
            assertTrue(destination.readText() in setOf("alphaalpha", "betabeta"))
            assertEquals(listOf(destination), directory.listFiles()!!.toList())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test fun aFailedWriteKeepsTheOldEntryAndDeletesTheTemporaryFile() {
        val directory = temporary.newFolder()
        val destination = directory.resolve("lyrics.json").apply { writeText("old") }
        try {
            LyricsCacheWriter.writeAtomically(destination) { file ->
                file.writeText("incomplete")
                throw IOException("synthetic failure")
            }
            fail("Expected the write to fail")
        } catch (_: IOException) {
            assertEquals("old", destination.readText())
            assertEquals(listOf(destination), directory.listFiles()!!.toList())
        }
    }
}
