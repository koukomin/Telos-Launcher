package de.mm20.launcher2.ui.files

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.UUID

class FilesTransferQueueTest {
    @Test fun aCancelledTransferRecoveredAfterRestartCleansOnlyStaging() = runBlocking {
        verifyCancellation(FilesTransferQueue.Status.CANCELLED)
    }

    @Test fun clearingHistoryImmediatelyAfterCancelDoesNotLoseCleanup() = runBlocking {
        verifyCancellation(FilesTransferQueue.Status.PAUSED)
    }

    private suspend fun verifyCancellation(status: FilesTransferQueue.Status) {
        val root = Files.createTempDirectory("files-queue-test").toFile()
        try {
            val source = File(root, "source.txt").apply { writeText("original") }
            val destination = File(root, "target").apply { mkdir() }
            val target = File(destination, "source.txt").apply { writeText("completed copy") }
            val journalDir = File(root, "journals").apply { mkdir() }
            val id = UUID.randomUUID().toString()
            val planId = UUID.randomUUID().toString()
            val partial = File(destination, ".telos-transfer-$planId-0.part").apply { writeText("partial") }
            val manifest = JSONObject()
                .put("version", 1).put("id", id).put("sources", JSONArray(listOf(source.path)))
                .put("destination", destination.path).put("move", true)
                .put("status", status.name).put("created", 1L).put("planId", planId)
                .put("entries", JSONArray().put(JSONObject()
                    .put("source", source.path).put("destination", target.path).put("directory", false)
                    .put("size", source.length()).put("modified", source.lastModified())
                    .put("identity", JSONObject.NULL).put("committed", true).put("digest", JSONObject.NULL)))
            val journal = File(journalDir, "$id.json").apply { writeText(manifest.toString()) }
            val queue = FilesTransferQueue(journalDir)

            withTimeout(5_000L) {
                queue.isRecovering.first { !it }
                if (status != FilesTransferQueue.Status.CANCELLED) queue.cancel(id)
                queue.clearHistory()
                while (queue.hasPending) delay(10)
            }
            queue.clearHistory()
            assertFalse(partial.exists())
            assertFalse(journal.exists())
            assertEquals("original", source.readText())
            assertEquals("completed copy", target.readText())
        } finally {
            root.deleteRecursively()
        }
    }
}
