package de.mm20.launcher2.ui.media.photos

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class PhotoEditorEncodingTest {
    @Test fun jpegQualityIsPassedToTheEncoderAndFailureIsReturned() {
        var observed = -1
        val result = encodeEditedPhoto(false, 62) { format, quality ->
            assertEquals(Bitmap.CompressFormat.JPEG, format)
            observed = quality
            false
        }
        assertFalse(result)
        assertEquals(62, observed)
    }

    @Test fun resolutionAppliesToTheCroppedCopyWithoutUpscaling() {
        val original = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        try {
            val crop = Adjust(0, false, 0f, 1f, 1f, 0, null, right = 0.5f)
            for ((limit, dimensions) in listOf(0 to (600 to 800), 1080 to (600 to 800), 400 to (300 to 400))) {
                val result = render(original, crop, limit)
                try {
                    assertEquals(dimensions, result.width to result.height)
                } finally {
                    result.recycle()
                }
            }
            assertFalse(original.isRecycled)
        } finally {
            original.recycle()
        }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun inkUsesCroppedOutputCoordinatesAndDoesNotChangeOriginal() {
        val original = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        original.eraseColor(android.graphics.Color.WHITE)
        val mark = PhotoMark(floatArrayOf(.25f, .75f), android.graphics.Color.RED, .1f, null)
        val copy = render(original, Adjust(0, false, 0f, 1f, 1f, 0, null, left = .5f, marks = listOf(mark)), 100)
        try {
            assertEquals(android.graphics.Color.RED, copy.getPixel(25, 75))
            assertEquals(android.graphics.Color.WHITE, copy.getPixel(75, 25))
            assertEquals(android.graphics.Color.WHITE, original.getPixel(250, 150))
        } finally {
            copy.recycle()
            original.recycle()
        }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun perspectiveSamplesTheInsetTopEdgeAndKeepsBottomCorners() {
        val original = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        original.eraseColor(android.graphics.Color.WHITE)
        android.graphics.Canvas(original).drawRect(0f, 0f, 65f, 200f,
            android.graphics.Paint().apply { color = android.graphics.Color.BLUE })
        val copy = render(original, Adjust(0, false, 0f, 1f, 1f, 0, null, perspectiveY = .25f), 200)
        try {
            assertEquals(android.graphics.Color.WHITE, copy.getPixel(5, 5))
            assertEquals(android.graphics.Color.BLUE, copy.getPixel(5, 95))
            assertEquals(android.graphics.Color.BLUE, original.getPixel(5, 5))
        } finally {
            copy.recycle()
            original.recycle()
        }
    }

    @Test fun pngRemainsLosslessAndJpegRejectsOutOfRangeQuality() {
        assertTrue(encodeEditedPhoto(true, 1) { format, quality ->
            assertEquals(Bitmap.CompressFormat.PNG, format)
            assertEquals(100, quality)
            true
        })
        encodeEditedPhoto(false, 250) { _, quality -> assertEquals(100, quality); true }
        encodeEditedPhoto(false, -1) { _, quality -> assertEquals(1, quality); true }
    }
}
