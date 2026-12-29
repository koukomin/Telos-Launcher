package de.mm20.launcher2.ui.media.stremio

import org.junit.Assert.*
import org.junit.Test

class BufferTargetTest {
    @Test fun acceptsShortCompleteMediaAndFullRequestedPrefix() {
        assertEquals(3L, bufferTarget(200, 3, null, 8))
        assertEquals(3L, bufferTarget(206, 3, "bytes 0-2/3", 8))
        assertEquals(8L, bufferTarget(206, 8, "bytes 0-7/20", 8))
    }
    @Test fun rejectsIncompleteAndNoninitialRanges() {
        for (range in listOf("bytes 0-2/99", "bytes 2-4/5", "bytes 0-7/8", null)) {
            assertThrows(IllegalArgumentException::class.java) { bufferTarget(206, 3, range, 8) }
        }
    }
}
