package de.mm20.launcher2.downloads

import okhttp3.RequestBody.Companion.asRequestBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

class UploadStagingTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun stagesInBoundedChunksAndRemovesTheFileAfterSuccess() {
        val size = 20L * 1024 * 1024
        var remaining = size
        var largestRead = 0
        val source = object : InputStream() {
            override fun read(): Int = error("Expected buffered reads")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                largestRead = maxOf(largestRead, length)
                if (remaining == 0L) return -1
                val count = minOf(remaining, length.toLong()).toInt()
                buffer.fill(0x5a, offset, offset + count)
                remaining -= count
                return count
            }
        }
        val uploadedSize = UploadStaging.withFile(temporary.root, { source }) { file ->
            assertEquals(size, file.length())
            assertEquals(size, file.asRequestBody().contentLength())
            file.length()
        }
        assertEquals(size, uploadedSize)
        assertTrue(largestRead <= 64 * 1024)
        assertTrue(temporary.root.listFiles()!!.isEmpty())
    }

    @Test fun requestBodyPreservesBytesAndConcurrentStagingIsIsolated() {
        val bytes = byteArrayOf(0, 1, 2, -1, 42)
        UploadStaging.withFile(temporary.root, { ByteArrayInputStream(bytes) }) { first ->
            UploadStaging.withFile(temporary.root, { ByteArrayInputStream(bytes) }) { second ->
                assertNotEquals(first, second)
                val sink = Buffer()
                second.asRequestBody().writeTo(sink)
                assertArrayEquals(bytes, sink.readByteArray())
            }
            assertTrue(first.exists())
        }
        assertTrue(temporary.root.listFiles()!!.isEmpty())
    }

    @Test fun sourceAndUploadFailuresCleanUpTheirOwnFiles() {
        assertThrows(IllegalStateException::class.java) {
            UploadStaging.withFile(temporary.root, { null }) { error("Unexpected upload") }
        }
        assertThrows(IOException::class.java) {
            UploadStaging.withFile(temporary.root, { object : InputStream() {
                override fun read(): Int = throw IOException("Read failed")
            } }) { error("Unexpected upload") }
        }
        assertThrows(IOException::class.java) {
            UploadStaging.withFile(temporary.root, { ByteArrayInputStream(byteArrayOf(1)) }) { throw IOException("Upload failed") }
        }
        assertTrue(temporary.root.listFiles()!!.isEmpty())
    }
}
