package de.mm20.launcher2.ui.media.photos

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoCropHandlesTest {
    @Test fun draggingBeyondTheImageKeepsTheOppositeCornerFixed() {
        val frame = Rect(.2f, .3f, .8f, .9f)
        val expanded = movePhotoCropCorner(frame, PhotoCropCorner.TopRight, Offset(2f, -2f))
        assertEquals(Rect(.2f, 0f, 1f, .9f), expanded)
    }

    @Test fun aDragCannotInvertOrCollapseTheCrop() {
        val frame = Rect(.2f, .1f, .8f, .9f)
        val shrunk = movePhotoCropCorner(frame, PhotoCropCorner.BottomLeft, Offset(2f, -2f))
        assertEquals(frame.top, shrunk.top, .00001f)
        assertEquals(frame.right, shrunk.right, .00001f)
        assertEquals(.01f, shrunk.width, .00001f)
        assertEquals(.01f, shrunk.height, .00001f)
        assertTrue(shrunk.left < shrunk.right && shrunk.top < shrunk.bottom)
    }
}
