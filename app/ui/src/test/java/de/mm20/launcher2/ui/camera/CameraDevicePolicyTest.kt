package de.mm20.launcher2.ui.camera

import org.junit.Assert.*
import org.junit.Test

class CameraDevicePolicyTest {
    @Test fun physicalBottomBecomesTheCorrectLandscapeEdge() {
        assertEquals(0, cameraEdgeDegrees(false, 0))
        assertEquals(180, cameraEdgeDegrees(false, 2))
        assertEquals(180, cameraEdgeDegrees(false, 1))
        assertEquals(0, cameraEdgeDegrees(false, 3))
        assertEquals(-90, cameraEdgeDegrees(true, 0))
        assertEquals(-90, cameraEdgeDegrees(true, 1))
        assertEquals(90, cameraEdgeDegrees(true, 2))
        assertEquals(90, cameraEdgeDegrees(true, 3))
    }

    @Test fun burstRetainsHalfSensorResolutionWithinBudget() {
        val max = CameraImageSizing.HDR_PIXELS
        assertTrue(CameraImageSizing.acceptsBracket(4096, 3072, 2))
        assertFalse(CameraImageSizing.acceptsBracket(8192, 6144, 2))
        assertEquals(2, CameraImageSizing.sampleSize(4096, 3072, max))
        assertEquals(4, CameraImageSizing.sampleSize(8192, 6144, max))
        assertEquals(4, CameraImageSizing.sampleSize(4208, 3120, max))
    }

    @Test fun cameraScaleKeepsPhysicalDensity() {
        for (dp in listOf(1f, 2.75f, 3.375f)) {
            val density = cameraControlDensity(dp)
            assertEquals(1f, density.fontScale, 0f)
            assertEquals(dp, density.density, 0f)
        }
    }

    @Test fun choosesFourByThreeInsteadOfWideCrop() {
        fun rank(w: Int, h: Int) = CameraImageSizing.pairRank(w, h, 4096, 3072)
        assertTrue(rank(4096, 3072) > rank(3840, 2160))
        assertTrue(rank(3200, 2400) > rank(3840, 2160))
        assertTrue(rank(4000, 3000) > rank(3840, 2160))
        assertTrue(rank(4096, 3072) > rank(8192, 6144))
        assertTrue(rank(4080, 3056) > rank(640, 480))
    }

    @Test fun keepsPortraitMetadataOnlyWhenDecoderDidNotRotate() {
        for (rotation in listOf(6, 8)) {
            assertEquals(rotation, CameraImageSizing.renderOrientation(rotation, 4096, 3072, 2040, 1528))
            assertEquals(1, CameraImageSizing.renderOrientation(rotation, 4096, 3072, 1528, 2040))
        }
        assertEquals(1, CameraImageSizing.renderOrientation(1, 4096, 3072, 2040, 1528))
    }
}
