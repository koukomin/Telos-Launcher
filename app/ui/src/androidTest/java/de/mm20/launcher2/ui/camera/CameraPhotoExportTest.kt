package de.mm20.launcher2.ui.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CameraPhotoExportTest {
    @Test fun exportOrientsCropsFiltersAndStampsTheActualImage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = File.createTempFile("source", ".jpg", context.cacheDir)
        val target = File.createTempFile("result", ".png", context.cacheDir)
        try {
            Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).let { bitmap ->
                try {
                    bitmap.eraseColor(Color.RED)
                    source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
                } finally { bitmap.recycle() }
            }
            ExifInterface(source).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                setAttribute(ExifInterface.TAG_ARTIST, "Test artist")
                saveAttributes()
            }
            encodeCameraPhoto(source, target, "PNG", true, null, CameraPhotoOptions(9f / 16, "Telos Camera", 1))
            val result = checkNotNull(BitmapFactory.decodeFile(target.path))
            try {
                assertEquals(360, result.width)
                assertEquals(640, result.height)
                val top = result.getPixel(10, 10)
                assertEquals(Color.red(top), Color.green(top))
                assertEquals(Color.red(top), Color.blue(top))
                assertTrue((result.height - 40 until result.height).any { y ->
                    (result.width / 2 until result.width).any { x -> Color.red(result.getPixel(x, y)) > 190 }
                })
            } finally { result.recycle() }
            assertNull(ExifInterface(target).getAttribute(ExifInterface.TAG_ARTIST))
            encodeCameraPhoto(source, target, "JPEG", true, null, CameraPhotoOptions(watermark = "My own text"))
            assertEquals("Test artist", ExifInterface(target).getAttribute(ExifInterface.TAG_ARTIST))
            assertEquals(0, ExifInterface(target).rotationDegrees)
        } finally {
            source.delete()
            target.delete()
        }
    }
}
