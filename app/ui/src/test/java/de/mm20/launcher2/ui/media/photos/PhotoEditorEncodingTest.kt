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
