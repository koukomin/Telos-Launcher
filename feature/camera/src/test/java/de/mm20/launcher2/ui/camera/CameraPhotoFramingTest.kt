package de.mm20.launcher2.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraPhotoFramingTest {
    @Test fun fullWindowCropsTheOrientedPhotoWithoutRescaling() {
        assertEquals(CameraCrop(480, 0, 1440, 3000), cameraCenterCrop(2400, 3000, 1080f / 2250))
        assertEquals(CameraCrop(0, 480, 3000, 1440), cameraCenterCrop(3000, 2400, 2250f / 1080))
    }

    @Test fun wideAndSquareCropsFollowDisplayOrientation() {
        assertEquals(CameraCrop(0, 375, 4000, 2250), cameraCenterCrop(4000, 3000, CameraPhotoFraming.Wide.aspect(1.6f)))
        assertEquals(CameraCrop(375, 0, 2250, 4000), cameraCenterCrop(3000, 4000, CameraPhotoFraming.Wide.aspect(0.6f)))
        assertEquals(CameraCrop(500, 0, 3000, 3000), cameraCenterCrop(4000, 3000, CameraPhotoFraming.Square.aspect(1.6f)))
    }

    @Test fun watermarkFallsBackToBrandAndKeepsCustomUnicode() {
        assertEquals("Telos Camera", cameraWatermarkText("   "))
        assertEquals("Δική μου 📷", cameraWatermarkText("  Δική μου\n📷 "))
        assertEquals("a".repeat(79), cameraWatermarkText("a".repeat(79) + "📷"))
    }
}
