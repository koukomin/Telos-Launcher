package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.rawBracket
import de.mm20.launcher2.services.camera.renderRawPixel
import de.mm20.launcher2.services.camera.RawFusion
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class RawFusionTest {
    @Test fun toneCurveIsMonotoneAndAnchored() {
        var last = -1
        for (i in 0..255) {
            val gray = i * 0x010101
            val out = renderRawPixel(gray, gray, gray) and 255
            assertTrue(out >= last)
            if (i == 0 || i == 255) assertEquals(i, out)
            if (i == 64) assertTrue(out > i)
            last = out
        }
    }

    @Test fun limits() {
        assertEquals(listOf(10L,40L,40L,80L), rawBracket(40,10,80))
        assertNull(rawBracket(39,10,80))
        assertNull(rawBracket(41,10,80))
        assertNull(rawBracket(200_000_000,1,500_000_000))
    }

    private fun image(value: (Int, Int) -> Int): ByteBuffer {
        val b = ByteBuffer.allocate(200 * 408).order(ByteOrder.nativeOrder())
        for (y in 0 until 200) for (x in 0 until 200) b.putShort(y * 408 + x * 2, value(x,y).toShort())
        return b
    }

    @Test fun protectsMotionAndClipping() {
        val f = RawFusion(200, 200, IntArray(4) { 64 }, 4095)
        f.add(image { _, _ -> 164 }, 408, 1.0, true)
        f.add(image { x, _ -> when (x) { 10 -> 4095; 11 -> 2000; else -> 504 } }, 408, 4.0, false)
        val out = f.data.asShortBuffer()
        assertEquals(164, out[210].toInt())
        assertEquals(164, out[211].toInt())
        assertEquals(172, out[212].toInt())
    }

    @Test fun blackNeverWrapsToUnsignedWhite() {
        val f = RawFusion(200, 200, IntArray(4) { 64 }, 4095)
        f.add(image { _, _ -> 0 }, 408, 1.0, true)
        f.add(image { _, _ -> 0 }, 408, 4.0, false)
        assertTrue((f.data.asShortBuffer()[2000].toInt() and 65535) <= 64)
    }

    @Test fun alignsEvenShift() {
        val f = RawFusion(200, 200, IntArray(4), 4095)
        fun pattern(x: Int, y: Int) = 100 + ((x * 71 + y * 43 + x * y) and 511)
        f.add(image(::pattern), 408, 1.0, true)
        f.add(image { x,y -> 4 * (pattern(x - 4, y + 2) + 2) }, 408, 4.0, false)
        assertEquals(pattern(50,60) + 2, f.data.asShortBuffer()[12050].toInt())
    }
}
