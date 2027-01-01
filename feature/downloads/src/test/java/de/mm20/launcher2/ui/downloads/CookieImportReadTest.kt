package de.mm20.launcher2.ui.downloads

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class CookieImportReadTest {

    /** Endless stream that counts how much of it was actually consumed. */
    private class CountingStream : InputStream() {
        var consumed = 0L
            private set

        override fun read(): Int {
            consumed++
            return 'x'.code
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            buffer.fill('x'.code.toByte(), offset, offset + length)
            consumed += length
            return length
        }
    }

    @Test
    fun readsSmallInputWhole() {
        val bytes = "a\tb\tc".toByteArray()
        assertArrayEquals(bytes, readBoundedBytes(ByteArrayInputStream(bytes), maxBytes = 1024))
    }

    @Test
    fun emptyInputReadsEmpty() {
        assertEquals(0, readBoundedBytes(ByteArrayInputStream(ByteArray(0)), maxBytes = 1024).size)
    }

    @Test
    fun stopsAtTheCapWithoutConsumingTheRest() {
        val stream = CountingStream()
        val result = readBoundedBytes(stream, maxBytes = 100_000)
        assertEquals(100_000, result.size)
        // The original bug read the whole file into memory and truncated afterwards.
        assertTrue("consumed ${stream.consumed}", stream.consumed <= 100_000)
    }

    @Test
    fun exactCapIsKeptWhole() {
        val bytes = ByteArray(4096) { (it % 251).toByte() }
        assertArrayEquals(bytes, readBoundedBytes(ByteArrayInputStream(bytes), maxBytes = 4096))
    }
}
