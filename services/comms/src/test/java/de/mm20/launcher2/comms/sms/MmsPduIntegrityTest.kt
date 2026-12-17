package de.mm20.launcher2.comms.sms

import org.junit.Assert.*
import org.junit.Test

class MmsPduIntegrityTest {
    private fun retrieved(vararg bytes: Int) = bytes.map(Int::toByte).toByteArray()

    @Test fun receivesCompleteTextPart() {
        val data = retrieved(0x84, 0xA3, 1, 1, 3, 0x83, 'h'.code, 'e'.code, 'y'.code)
        val message = MmsPdu.parseRetrieved(data)!!
        assertEquals(1, message.parts.size)
        assertEquals("text/plain", message.parts[0].contentType)
        assertArrayEquals("hey".toByteArray(), message.parts[0].data)
    }

    @Test fun rejectsTruncatedPartAndHeader() {
        assertNull(MmsPdu.parseRetrieved(retrieved(0x84, 0xA3, 1, 1, 3, 0x83, 'h'.code)))
        assertNull(MmsPdu.parseRetrieved(retrieved(0x84, 0xA3, 1, 4, 0, 0x83)))
    }

    @Test fun rejectsImpossiblePartCount() {
        assertNull(MmsPdu.parseRetrieved(retrieved(0x84, 0xA3, 100)))
    }
}
