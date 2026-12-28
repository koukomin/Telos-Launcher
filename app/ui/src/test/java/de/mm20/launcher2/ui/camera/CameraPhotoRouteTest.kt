package de.mm20.launcher2.ui.camera

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class CameraPhotoRouteTest {
    @Test fun onlyOriginalJpegMaySkipProcessing() {
        val options = CameraPhotoOptions()
        assertTrue(options.canKeepOriginalJpeg("JPEG", true))
        assertFalse(options.canKeepOriginalJpeg("JPEG", false))
        assertFalse(options.canKeepOriginalJpeg("PNG", true))
        assertFalse(options.canKeepOriginalJpeg("WebP", true))
        for (edited in listOf(
            options.copy(aspect = 1f), options.copy(watermark = "Telos"), options.copy(filter = 1),
            options.copy(brackets = listOf(File("sample.jpg"))),
        )) assertFalse(edited.canKeepOriginalJpeg("JPEG", true))
    }
}
