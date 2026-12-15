package de.mm20.launcher2.comms.sms

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Test

class MmsAttachmentReaderTest {
    @Test fun acceptsDataAtTheExistingLimitWithoutChangingIt() {
        val data = ByteArray(257) { it.toByte() }
        assertArrayEquals(data, readMmsAttachment(ByteArrayInputStream(data), data.size))
        assertArrayEquals(byteArrayOf(), readMmsAttachment(ByteArrayInputStream(byteArrayOf()), 0))
    }

    @Test fun rejectsOversizedInputWithoutReadingTheWholeStream() {
        var read = 0
        val input = object : InputStream() {
            override fun read(): Int { read++; return 42 }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                repeat(len) { b[off + it] = 42 }
                read += len
                return len
            }
        }
        assertNull(readMmsAttachment(input, 10_000))
        assertEquals(10_001, read)
    }

    @Test fun handlesStreamsThatTemporarilyReturnZero() {
        val input = object : InputStream() {
            private var next = 0
            override fun read(): Int = if (next++ == 0) 7 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        }
        assertArrayEquals(byteArrayOf(7), readMmsAttachment(input, 1))
    }
}
