package de.mm20.launcher2.icons

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class IconMemoryCacheTest {
    private val cache = IconMemoryCache(4)
    private val key = IconCacheKey("app", 1, 2, 3, 4, 48)

    @Test fun differentSizesLoadIndependentlyAndRepeatRequestsReuseTheIcon() = runBlocking {
        val requested = mutableListOf<Int>()
        suspend fun load(size: Int): LauncherIcon? = cache.getOrLoad(key.copy(size = size)) {
            requested += size
            StaticLauncherIcon(ColorLayer(size), TransparentLayer)
        }
        val small = load(48)
        val large = load(192)
        assertNotSame(small, large)
        assertSame(small, load(48))
        assertEquals(listOf(48, 192), requested)
    }

    @Test fun editedAttributesAreDistinctAndMissingIconsAreRetried() = runBlocking {
        val initial = cache.getOrLoad(key) { StaticLauncherIcon(ColorLayer(1), TransparentLayer) }
        val edited = cache.getOrLoad(key.copy(searchableHash = 7)) { StaticLauncherIcon(ColorLayer(2), TransparentLayer) }
        assertNotSame(initial, edited)
        assertNull(cache.getOrLoad(key.copy(size = 96)) { null })
        var calls = 0
        cache.getOrLoad(key.copy(size = 96)) { calls++; StaticLauncherIcon(ColorLayer(3), TransparentLayer) }
        assertEquals(1, calls)
    }

    @Test fun preloadUsesTheDisplayedDrawerSize() {
        assertEquals(144, drawerPreloadPixels(48, 3f))
        assertEquals(120, drawerPreloadPixels(48, 2.5f))
        assertEquals(1, drawerPreloadPixels(0, 0f))
    }
}
