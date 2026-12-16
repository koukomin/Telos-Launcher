package de.mm20.launcher2.ui.media.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PhotoSharingDeviceTest {
    @Test fun pngSharingKeepsAlphaAndRemovesExif() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = File.createTempFile("alpha-test-", ".png", context.cacheDir)
        var clean: File? = null
        try {
            val image = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            image.setPixel(1, 1, Color.RED)
            try { source.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
            finally { image.recycle() }
            ExifInterface(source).apply {
                setAttribute(ExifInterface.TAG_ARTIST, "Synthetic author")
                saveAttributes()
            }
            assertEquals("Synthetic author", ExifInterface(source).getAttribute(ExifInterface.TAG_ARTIST))
            val output = checkNotNull(PhotoExif.cleanCopy(context, Uri.fromFile(source), png = true))
            clean = output
            val copy = checkNotNull(BitmapFactory.decodeFile(output.path))
            try {
                assertEquals(Color.TRANSPARENT, copy.getPixel(0, 0))
                assertEquals(Color.RED, copy.getPixel(1, 1))
            } finally { copy.recycle() }
            assertNull(ExifInterface(output).getAttribute(ExifInterface.TAG_ARTIST))
        } finally {
            source.delete()
            clean?.delete()
        }
    }
}
