package de.mm20.launcher2.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPhotoEffectTest {
    @Test fun starburstDoesNotMarkBrightFlatAreas() {
        assertTrue(cameraHighlights(IntArray(32 * 32) { 250 }, 32, 32).isEmpty())
    }

    @Test fun starburstFindsSeparatedHighlightsAndKeepsJustOneNearEachPoint() {
        val luma = IntArray(40 * 40) { 34 }
        luma[10 * 40 + 10] = 253
        luma[10 * 40 + 11] = 230
        luma[28 * 40 + 30] = 245
        assertEquals(listOf(10 to 10, 30 to 28), cameraHighlights(luma, 40, 40).map { it.x to it.y })
    }
}
