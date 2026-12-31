package de.mm20.launcher2.ui.media.photos

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoEditorCropTest {
    @Test fun freeCropUsesSelectedPixelsAndKeepsTransparency() {
        val source = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        source.setPixel(1, 1, Color.RED)
        source.setPixel(2, 2, Color.BLUE)
        val result = render(source, Adjust(0, false, 0f, 1f, 1f, 0, null, .25f, .75f, .25f, .75f))
        try {
            assertEquals(2, result.width)
            assertEquals(2, result.height)
            assertEquals(Color.RED, result.getPixel(0, 0))
            assertEquals(Color.BLUE, result.getPixel(1, 1))
            assertEquals(Color.TRANSPARENT, result.getPixel(0, 1))
        } finally { result.recycle(); source.recycle() }
    }
}
