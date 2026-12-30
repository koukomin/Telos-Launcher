package de.mm20.launcher2.ui.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.*
import org.junit.Test

class ViewerZoomTest {
    @Test fun releaseDoesNotCorruptTranslation() {
        assertFalse(validViewerGesture(Offset.Unspecified, 1f))
        assertFalse(validViewerGesture(Offset(Float.NaN, 1f), 1f))
        assertFalse(validViewerGesture(Offset.Zero, Float.NaN))
        assertTrue(validViewerGesture(Offset(10f, 20f), 1f))
    }

    @Test fun letterboxStaysCentered() {
        assertEquals(Offset(500f, 0f), viewerPanLimit(Size(1000f, 1500f), 2f, 2f))
        assertEquals(Offset(0f, 500f), viewerPanLimit(Size(1500f, 1000f), .5f, 2f))
        assertEquals(Offset.Zero, viewerPanLimit(Size(1080f, 2354f), 1f, 1f))
    }
}
