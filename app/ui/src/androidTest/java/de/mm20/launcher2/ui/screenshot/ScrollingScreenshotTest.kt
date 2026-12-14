package de.mm20.launcher2.ui.screenshot

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScrollingScreenshotTest {
    @Test fun keepsTheFirstHeaderAndLastFooterWithoutDuplicatingOverlappingRows() {
        fun color(value: Int) = Color.rgb(value, 0, 0)
        fun frame(offset: Int, header: Int, footer: Int): Bitmap {
            val colors = IntArray(4 * 52) { index ->
                val row = index / 4
                color(when {
                    row < 3 -> header
                    row >= 48 -> footer
                    else -> row - 3 + offset
                })
            }
            return Bitmap.createBitmap(colors, 4, 52, Bitmap.Config.ARGB_8888)
        }
        val first = frame(0, 200, 210)
        val last = frame(5, 201, 211)
        val stitched = ScreenshotController.stitch(listOf(first, last), 3, 4)
        try {
            assertEquals(57, stitched.height)
            assertEquals(color(200), stitched.getPixel(0, 2))
            for (row in 0 until 50) assertEquals(color(row), stitched.getPixel(0, 3 + row))
            assertEquals(color(211), stitched.getPixel(0, 56))
        } finally {
            stitched.recycle()
            first.recycle()
            last.recycle()
        }
    }
}
