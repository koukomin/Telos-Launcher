package de.mm20.launcher2.data.comms

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VirtualAppAdaptiveIconsTest {
    @Test fun everyBuiltInAppUsesAFullBackgroundAndSeparateForeground() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apps = CommsVirtualAppProvider(context).getVirtualApps() +
            ToolsVirtualAppProvider(context).getVirtualApps() +
            TrashVirtualAppProvider(context).getVirtualApps()
        assertTrue(apps.isNotEmpty())
        val plate = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(plate)
        val pixels = IntArray(plate.width * plate.height)
        for (app in apps) {
            val icon = app.loadIcon(context, 96, false) as? StaticLauncherIcon
            assertNotNull(app.domain, icon)
            val background = icon!!.backgroundLayer as? StaticIconLayer
            // The plate can be a solid or a gradient. It must fill the complete mask.
            val drawable = requireNotNull(background?.icon) { app.domain }
            val bounds = Rect(drawable.bounds)
            plate.eraseColor(Color.TRANSPARENT)
            try {
                drawable.setBounds(0, 0, plate.width, plate.height)
                drawable.draw(canvas)
            } finally {
                drawable.bounds = bounds
            }
            plate.getPixels(pixels, 0, plate.width, 0, 0, plate.width, plate.height)
            assertTrue(app.domain, pixels.all { Color.alpha(it) == 255 })
            assertTrue(app.domain, icon.foregroundLayer is StaticIconLayer)
        }
    }
}
