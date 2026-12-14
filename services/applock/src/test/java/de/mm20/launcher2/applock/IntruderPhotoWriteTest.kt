package de.mm20.launcher2.applock

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IntruderPhotoWriteTest {
    private val bytes = byteArrayOf(1, 2, 3)

    @Test
    fun `successful write returns the created document`() {
        val stream = ByteArrayOutputStream()
        val result = writeIntruderPhoto({ "photo" }, { stream }, {}, bytes, {})
        assertEquals("photo", result)
        assertArrayEquals(bytes, stream.toByteArray())
    }

    @Test
    fun `null stream and write failure remove incomplete document`() {
        for (open in listOf<() -> OutputStream?>(
            { null },
            { object : OutputStream() { override fun write(b: Int) { throw IOException("write failed") } } },
        )) {
            val deleted = mutableListOf<String>()
            val result = writeIntruderPhoto({ "photo" }, { open() }, { deleted.add(it) }, bytes, {})
            assertNull(result)
            assertEquals(listOf("photo"), deleted)
        }
    }

    @Test
    fun `creation or cleanup failures do not report success`() {
        assertNull(writeIntruderPhoto<String>({ throw IOException("create failed") }, { null }, {}, bytes, {}))
        val result = writeIntruderPhoto({ "photo" }, { null }, { throw IOException("delete failed") }, bytes, {})
        assertNull(result)
    }
}
