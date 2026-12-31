package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.writeCameraJpeg

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class CameraJpegWriterTest {
    @Test fun streamsOnlyValidPlaneBytesIncludingPartialTail() {
        val bytes = ByteArray(170_000) { it.toByte() }
        val buffer = ByteBuffer.allocateDirect(bytes.size)
        buffer.put(bytes)
        buffer.position(7)
        buffer.limit(bytes.size - 1)
        val out = object : ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) {
                assertTrue(len <= 65536)
                super.write(b, off, len)
            }
        }
        writeCameraJpeg(buffer.asReadOnlyBuffer(), out)
        assertArrayEquals(bytes.copyOfRange(7, bytes.lastIndex), out.toByteArray())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyPlane() = writeCameraJpeg(ByteBuffer.allocate(0), ByteArrayOutputStream())
}
