package de.mm20.launcher2.ui.component

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import de.mm20.launcher2.icons.BitmapLayer
import de.mm20.launcher2.icons.ColorLayer
import de.mm20.launcher2.icons.GridLayer
import de.mm20.launcher2.icons.LauncherIconRenderSettings
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.TransparentLayer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

/** Real GPU bitmaps must survive later software composition of previews and folder icons. */
class HardwareIconRenderingTest {
    private fun settings(size: Int) =
        LauncherIconRenderSettings(size, Color.WHITE, Color.BLACK, 50, 50)

    @Test
    fun hardwarePreviewCanBeRenderedAgainAtAnotherSize() = runBlocking {
        val preview = StaticLauncherIcon(ColorLayer(Color.RED), TransparentLayer).hardware()
        val source = (preview.foregroundLayer as BitmapLayer).bitmap
        assertEquals(Bitmap.Config.HARDWARE, source.config)
        val rendered = preview.render(settings(48))
        assertEquals(Bitmap.Config.ARGB_8888, rendered.config)
        assertTrue(Color.alpha(rendered.getPixel(24, 24)) > 0)
        assertFalse("A preview can be shared by other consumers", source.isRecycled)
        assertSame(rendered, preview.render(settings(48)))
        val resized = preview.render(settings(96))
        assertEquals(96, resized.width)
        assertFalse(source.isRecycled)
    }

    @Test
    fun simultaneousRequestsShareOneCompletedRender() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val draws = AtomicInteger()
        val drawable = object : ColorDrawable(Color.RED) {
            override fun draw(canvas: Canvas) {
                draws.incrementAndGet()
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                super.draw(canvas)
            }
        }
        val icon = StaticLauncherIcon(StaticIconLayer(drawable, 1f), TransparentLayer)
        val first = async { icon.render(settings(48)) }
        try {
            withContext(Dispatchers.IO) {
                assertTrue("first render did not start", entered.await(5, TimeUnit.SECONDS))
            }
            // Start inline so the second request reads the empty cache before the first completes.
            val second = async(start = CoroutineStart.UNDISPATCHED) { icon.render(settings(48)) }
            release.countDown()
            val firstBitmap = first.await()
            assertSame(firstBitmap, second.await())
            assertEquals(Color.RED, firstBitmap.getPixel(24, 24))
            assertEquals(1, draws.get())
        } finally {
            release.countDown()
        }
    }

    @Test
    fun nestedFolderGridComposesHardwareLayersWithoutRecyclingTheSource() = runBlocking {
        val software = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        software.eraseColor(Color.GREEN)
        val hardware = requireNotNull(software.copy(Bitmap.Config.HARDWARE, false))
        software.recycle()
        try {
            val tile = BitmapLayer(hardware)
            val grid = GridLayer(List(4) { tile })
            val folder = StaticLauncherIcon(GridLayer(List(4) { grid }), TransparentLayer)
            val rendered = folder.render(settings(96))
            for ((x, y) in listOf(12 to 12, 60 to 12, 12 to 60, 60 to 60)) {
                assertEquals(Color.GREEN, rendered.getPixel(x, y))
            }
            assertFalse(hardware.isRecycled)
        } finally {
            hardware.recycle()
        }
    }
}
