package de.mm20.launcher2.icons

import android.util.LruCache

// INVARIANT: provider output can depend on size; fields stay separate to avoid concatenation collisions.
internal data class IconCacheKey(
    val searchableKey: String,
    val searchableHash: Int,
    val customIconHash: Int,
    val providersHash: Int,
    val transformationsHash: Int,
    val size: Int,
)

internal class IconMemoryCache(maxSize: Int) {
    private val cache = LruCache<IconCacheKey, LauncherIcon>(maxSize)

    fun resize(size: Int) = cache.resize(size)
    fun clear() = cache.evictAll()

    suspend fun getOrLoad(key: IconCacheKey, loader: suspend () -> LauncherIcon?): LauncherIcon? {
        cache.get(key)?.let { return it }
        return loader()?.also { cache.put(key, it) }
    }
}

internal fun drawerPreloadPixels(iconDp: Int, density: Float): Int =
    (iconDp * density).toInt().coerceAtLeast(1)
