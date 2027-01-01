package de.mm20.launcher2.ui.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
}
