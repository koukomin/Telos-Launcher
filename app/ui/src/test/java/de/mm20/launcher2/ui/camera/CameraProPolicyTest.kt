package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.usableProRanges
import de.mm20.launcher2.services.camera.balancePresets
import de.mm20.launcher2.services.camera.relativeZoom
import de.mm20.launcher2.services.camera.zoomStops

import org.junit.Assert.*
import org.junit.Test

class CameraProPolicyTest {
    @Test fun hidesIncompleteOrFixedControls() {
        assertFalse(usableProRanges(null, 800, 100, 1000))
        assertFalse(usableProRanges(100, 100, 100, 1000))
        assertFalse(usableProRanges(100, 800, 0, 1000))
        assertFalse(usableProRanges(100, 800, 30_000_000_000L, 60_000_000_000L))
        assertTrue(usableProRanges(100, 800, 100, 60_000_000_000L))
    }

    @Test fun excludesOffAndUnknownModes() {
        assertEquals(listOf(1, 4, 7), balancePresets(listOf(0, 1, 4, 7, 7, 99)).map { it.first })
        assertEquals(1, balancePresets(listOf(0, 1)).size)
    }

    @Test fun physicalStopsRespectSensorWidthAndZoomLimits() {
        assertEquals(3f, relativeZoom(9f, 4f, 6f, 8f)!!, .001f)
        assertNull(relativeZoom(5f, 0f, 6f, 8f))
        assertEquals(listOf(.67f, 1f, 2f, 3f, 7f),
            zoomStops(.67f, 8f, listOf(.68f, 1.01f, 3f, 9f, Float.NaN)))
        assertEquals(listOf(1f), zoomStops(1f, 1f, emptyList()))
    }
}
