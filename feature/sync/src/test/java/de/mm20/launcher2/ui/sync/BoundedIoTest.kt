package de.mm20.launcher2.ui.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class BoundedIoTest {

    @Test
    fun readBoundedTextCapsOutput() {
        assertEquals("abc", readBoundedText(ByteArrayInputStream("abc".toByteArray()), 3))
        assertThrows(IllegalStateException::class.java) {
            readBoundedText(ByteArrayInputStream("abcd".toByteArray()), 3)
        }
    }

    @Test
    fun copyBoundedCapsDownload() {
        val out = ByteArrayOutputStream()
        assertEquals(3L, copyBounded(ByteArrayInputStream("abc".toByteArray()), out, 3))
        assertEquals("abc", out.toString(Charsets.UTF_8))
        assertThrows(SecurityException::class.java) {
            copyBounded(ByteArrayInputStream("abcd".toByteArray()), ByteArrayOutputStream(), 3)
        }
    }
    @Test
    fun subprocessReturnsOnlyCompleteStdout() {
        assertEquals("abc", runShortCommand(listOf("sh", "-c", "cat; printf ignored >&2"), stdin = "abc"))
        assertThrows(IllegalStateException::class.java) {
            runShortCommand(listOf("sh", "-c", "printf abcd"), maxOutputBytes = 3)
        }
    }

    @Test
    fun blockedStdinIsAlsoBoundedByDeadline() {
        val started = System.nanoTime()
        assertThrows(IllegalStateException::class.java) {
            runShortCommand(listOf("sh", "-c", "exec sleep 10"), stdin = "a".repeat(1_000_000), timeoutMillis = 200)
        }
        assertTrue(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 5000)
    }
}
