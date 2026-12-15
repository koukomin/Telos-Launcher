package de.mm20.launcher2.data.comms

import android.graphics.drawable.ColorDrawable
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
        for (app in apps) {
            val icon = app.loadIcon(context, 96, false) as? StaticLauncherIcon
            assertNotNull(app.domain, icon)
            val background = icon!!.backgroundLayer as? StaticIconLayer
            assertTrue(app.domain, background?.icon is ColorDrawable)
            assertTrue(app.domain, icon.foregroundLayer is StaticIconLayer)
        }
    }
}
