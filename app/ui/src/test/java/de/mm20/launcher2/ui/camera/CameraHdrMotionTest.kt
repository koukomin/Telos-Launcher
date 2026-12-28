package de.mm20.launcher2.ui.camera

import org.junit.Assert.*
import org.junit.Test

class CameraHdrMotionTest {
    @Test fun detectsBothAxesAfterAlignment() {
        for (step in listOf(1, 5)) {
            val base = IntArray(25)
            val frame = IntArray(25)
            base[12 + step] = 0xffffff
            frame[13 - step] = 0x888888
            assertTrue(hdrEdgeMoved(base, frame, 12, 13, 5))
            frame[13 + step] = 0xcccccc
            assertFalse(hdrEdgeMoved(base, frame, 12, 13, 5))
        }
    }

    @Test fun ignoresSmallNoiseReversals() {
        val base = IntArray(9)
        val frame = IntArray(9)
        base[5] = 0xffffff
        frame[3] = 0x080808
        assertFalse(hdrEdgeMoved(base, frame, 4, 4, 3))
    }
}
