package de.mm20.launcher2.icons

import android.graphics.Color
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconRenderTest {
    private val icon = StaticLauncherIcon(TransparentLayer, ColorLayer())
    private val red = LauncherIconRenderSettings(32, Color.WHITE, Color.RED, 10, 90)
    private val blue = red.copy(bgThemeColor = Color.BLUE)

    @After fun clearCache() {
        RenderedLauncherIconCache.setAutomatic(false)
        RenderedLauncherIconCache.refreshBudget(RuntimeEnvironment.getApplication())
        RenderedLauncherIconCache.clear()
    }

    @Test fun cachedBitmapSurvivesReuseAndThemeChangesDoNotMutateIt() = runBlocking {
        val first = icon.render(red)
        assertSame(first, icon.render(red))
        val second = icon.render(blue)
        assertNotSame(first, second)
        assertEquals(Color.RED, first.getPixel(0, 0))
        assertEquals(Color.BLUE, second.getPixel(0, 0))
        assertSame(first, icon.getCachedBitmap(red))
    }

    @Test fun cacheIsBoundedAndCanBeCleared() = runBlocking {
        icon.render(red)
        icon.render(red.copy(size = 1024))
        assertNull(icon.getCachedBitmap(red))
        RenderedLauncherIconCache.clear()
        assertNull(icon.getCachedBitmap(red.copy(size = 1024)))
    }

    @Test fun memoryPressureShrinksAutomaticBudgetAndManualModeRestoresDefault() {
        RenderedLauncherIconCache.setAutomatic(true)
        RenderedLauncherIconCache.onMemoryPressure()
        assertEquals(1024 * 1024, RenderedLauncherIconCache.limitBytes())
        RenderedLauncherIconCache.setAutomatic(false)
        RenderedLauncherIconCache.refreshBudget(RuntimeEnvironment.getApplication())
        assertEquals(4 * 1024 * 1024, RenderedLauncherIconCache.limitBytes())
    }
}
