package de.mm20.launcher2.ui.media.stremio

import android.content.Context
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.CacheKeyFactory
import java.security.MessageDigest
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.util.TreeSet

/** Process-local handle; each player process has a separate disk directory/lock. Obtain only on IO. */
internal object StremioStreamCache {
    private var cache: SimpleCache? = null
    private val evictor = BudgetEvictor()
    @Synchronized fun obtain(context: Context, bytes: Long): SimpleCache {
        evictor.maximum = bytes
        evictor.storageDirectory = context.applicationContext.cacheDir
        val instance = cache ?: SimpleCache(
            File(context.applicationContext.cacheDir, if (de.mm20.launcher2.base.ProcessInfo.isolatedPlayer)
                "stremio-http-isolated" else "stremio-http-main"),
            evictor, StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it }
        evictor.trim(instance)
        return instance
    }

    private class VideoUse {
        var operations = 0
        var readers = 0
        var purgeOnClose = false
    }

    private val videos = mutableMapOf<String, VideoUse>()

    // INVARIANT: coordinate a purge with every open source (including segment writers)
    // in this process. Media3 has a distinct cache directory in each player process.
    internal class VideoScope(private val cache: Cache, videoId: String, url: String) : CacheKeyFactory {
        private val prefix = "video:" + android.util.Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest("${videoId.length}:$videoId$url".toByteArray()),
            android.util.Base64.NO_WRAP,
        ) + ":"

        override fun buildCacheKey(dataSpec: DataSpec) = prefix + CacheKeyFactory.DEFAULT.buildCacheKey(dataSpec)

        fun acquire() = withVideoUse { it.readers++ }

        fun release() = withVideoUse { use ->
            if (use.readers > 0 && --use.readers == 0 && use.purgeOnClose) {
                use.purgeOnClose = false
                purge()
            }
        }

        fun completed() = withVideoUse { use ->
            if (use.readers > 0) use.purgeOnClose = true else purge()
        }

        private inline fun withVideoUse(action: (VideoUse) -> Unit) {
            val use = synchronized(videos) {
                videos.getOrPut(prefix) { VideoUse() }.also { it.operations++ }
            }
            try {
                // Serialize opening and purging this video. Do not hold the registry lock during I/O.
                synchronized(use) { action(use) }
            } finally {
                synchronized(videos) {
                    // Keep the same monitor while sources are open or any operation can still use it.
                    if (--use.operations == 0 && use.readers == 0) videos.remove(prefix)
                }
            }
        }

        private fun purge() {
            // Best effort, like cache initialization: IO failure must not stop playback.
            runCatching { cache.keys.filter { it.startsWith(prefix) }.forEach(cache::removeResource) }
        }
    }

    /** Cache invokes listeners under its lock. Updating only the volatile budget avoids lock inversion. */
    internal class BudgetEvictor : CacheEvictor {
        @Volatile var maximum = 5L * 1024 * 1024 * 1024
        @Volatile var storageDirectory: File? = null
        private val spans = TreeSet(compareBy<CacheSpan>({ it.lastTouchTimestamp }, { it.key }, { it.position }))
        private var size = 0L
        override fun requiresCacheSpanTouches() = true
        override fun onCacheInitialized() = Unit
        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
            evict(cache, if (length == C.LENGTH_UNSET.toLong()) 0 else length.coerceAtLeast(0))
        }
        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            if (spans.add(span)) size += span.length
            evict(cache, 0)
        }
        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            if (spans.remove(span)) size -= span.length
        }
        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            onSpanRemoved(cache, oldSpan)
            // The cache is handing this span to a reader; do not evict it during that handoff.
            if (spans.add(newSpan)) size += newSpan.length
        }
        fun trim(cache: Cache) { synchronized(cache) { evict(cache, 0) } }
        private fun evict(cache: Cache, incoming: Long) {
            while (spans.isNotEmpty()) {
                val dir = storageDirectory
                val reserve = dir?.totalSpace?.let(::stremioStorageReserve) ?: 0L
                val free = if (reserve > 0) dir?.usableSpace ?: -1L else -1L
                if (!stremioCacheNeedsEviction(size, maximum, incoming, free, reserve)) break
                cache.removeSpan(spans.first())
            }
        }
    }
}

/** Keep 5% free, bounded to 512 MiB–2 GiB and at most 10% on very small volumes. */
internal fun stremioStorageReserve(total: Long): Long = if (total <= 0) 0 else
    (total / 20).coerceIn(512L * 1024 * 1024, 2L * 1024 * 1024 * 1024).coerceAtMost(total / 10)

internal fun stremioCacheNeedsEviction(size: Long, maximum: Long, incoming: Long, free: Long, reserve: Long): Boolean {
    val sizeExceeded = size > maximum || incoming > (maximum - size).coerceAtLeast(0)
    val storageLow = free >= 0 && reserve > 0 && (free < reserve || incoming > (free - reserve).coerceAtLeast(0))
    return sizeExceeded || storageLow
}

/** Split long reads into removable spans so the LRU budget applies during playback. */
internal class FragmentedCacheDataSource(
    private val delegate: DataSource,
    private val video: StremioStreamCache.VideoScope?,
) : DataSource by delegate {
    private var acquired = false

    override fun open(dataSpec: DataSpec): Long {
        check(!acquired)
        video?.acquire()
        acquired = true
        // DataSource callers must close even after an unsuccessful open.
        return delegate.open(
            dataSpec.buildUpon().setFlags(dataSpec.flags or DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION).build(),
        )
    }

    override fun close() {
        try {
            delegate.close()
        } finally {
            if (acquired) {
                acquired = false
                video?.release()
            }
        }
    }

    class Factory(
        private val delegate: DataSource.Factory,
        val video: StremioStreamCache.VideoScope? = null,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = FragmentedCacheDataSource(delegate.createDataSource(), video)
    }
}
