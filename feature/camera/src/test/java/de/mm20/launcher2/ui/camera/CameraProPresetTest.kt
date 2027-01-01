package de.mm20.launcher2.ui.camera

import org.junit.Assert.*
import org.junit.Test

class CameraProPresetTest {
    @Test fun savesAndRestoresManualAndAutoFocus() {
        val manual = CameraProPreset(640, 40f, 5, 1.2f)
        assertEquals(manual, CameraProPreset.decode(manual.encode()))
        val auto = manual.copy(focusDiopters = null)
        assertEquals(auto, CameraProPreset.decode(auto.encode()))
        assertNotEquals(CameraProPreset.key("0", 1), CameraProPreset.key("1", 1))
        assertNotEquals(CameraProPreset.key("0", 0), CameraProPreset.key("0", 1))
    }

    @Test fun rejectsMalformedOrNonFiniteValues() {
        for (invalid in listOf(null, "old", "0|10|1|auto", "100|NaN|1|auto",
            "100|-1|1|auto", "100|10|-1|auto", "100|10|1|Infinity",
            "100|10|1|-1", "100|10|1|broken")) {
            assertNull(CameraProPreset.decode(invalid))
        }
    }

    @Test fun restoresOnlySupportedValues() {
        val stored = CameraProPreset(1600, 100f, 5, 2.5f)
        val restored = stored.forCapabilities(50, 800, 0.1f, 50f, listOf(1, 2), 1, 0f)
        assertEquals(CameraProPreset(800, 50f, 1, null), restored)
        val focus = stored.forCapabilities(50, 3200, 0.1f, 200f, listOf(1, 5), 1, 1.5f)
        assertEquals(stored.copy(focusDiopters = 1.5f), focus)
        assertNull(stored.forCapabilities(0, 0, 0f, 0f, emptyList(), 1, 0f))
    }

    @Test fun detectsPreviewAreasNotJustLargestBin() {
        val middle = List(32) { if (it in 8..12) 1f else 0f }
        assertEquals(CameraPreviewClipping(false, false), cameraPreviewClipping(middle))
        val white = middle.toMutableList().apply { set(29, 1f) }
        assertEquals(CameraPreviewClipping(false, true), cameraPreviewClipping(white))
        val both = white.apply { set(2, 1f) }
        assertEquals(CameraPreviewClipping(true, true), cameraPreviewClipping(both))
        val isolatedEdge = List(32) { if (it == 0) 0.25f else if (it in 5..24) 1f else 0f }
        assertEquals(CameraPreviewClipping(false, false), cameraPreviewClipping(isolatedEdge))
        assertNull(cameraPreviewClipping(emptyList()))
        assertNull(cameraPreviewClipping(List(32) { 0f }))
        assertNull(cameraPreviewClipping(List(32) { Float.NaN }))
    }
}
