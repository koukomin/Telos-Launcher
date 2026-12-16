package de.mm20.launcher2.comms.sms

import org.junit.Assert.*
import org.junit.Test

class MmsPartsTest {
    @Test fun everySelectedAttachmentIsRequiredBeforeSending() {
        val read = mutableListOf<Int>()
        val result = prepareMmsParts("Hello", listOf("first", "missing", "last")) { name, index ->
            read += index
            if (name == "missing") null else MmsPart("image/jpeg", name, byteArrayOf(1))
        }
        assertNull(result)
        assertEquals(listOf(0, 1), read)
    }

    @Test fun textAndAttachmentsKeepTheirOrderAndContent() {
        val result = prepareMmsParts(" Hello ", listOf("a", "b")) { name, _ ->
            MmsPart("image/jpeg", name, name.toByteArray())
        }!!
        assertEquals(listOf("text.txt", "a", "b"), result.map { it.name })
        assertArrayEquals("Hello".toByteArray(), result.first().data)
    }

    @Test fun emptyMessageCannotBeSent() {
        assertNull(prepareMmsParts<String>("  ", emptyList()) { _, _ -> error("unexpected read") })
    }
}
