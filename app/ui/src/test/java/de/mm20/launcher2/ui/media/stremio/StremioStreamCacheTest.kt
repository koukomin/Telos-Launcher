@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package de.mm20.launcher2.ui.media.stremio

import android.app.Application
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class StremioStreamCacheTest {
    @get:Rule val temporary = TemporaryFolder()
    private val fragment = 1024 * 1024
    private val uri = Uri.parse("https://example.test/movie")

    private fun fill(cache: SimpleCache): ByteArray {
        val expected = ByteArray(3 * fragment) { (it % 251).toByte() }
        val sink = CacheDataSink.Factory().setCache(cache).setFragmentSize(fragment.toLong())
        val upstream = DataSource.Factory { ByteArrayDataSource(expected) }
        val cached = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream)
            .setCacheWriteDataSinkFactory(sink)
        val source = FragmentedCacheDataSource.Factory(cached).createDataSource()
        val result = ByteArrayOutputStream()
        try {
            source.open(DataSpec(uri))
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = source.read(buffer, 0, buffer.size)
                if (count == -1) break
                result.write(buffer, 0, count)
            }
        } finally { source.close() }
        assertArrayEquals(expected, result.toByteArray())
        return expected
    }

    @Test fun longReadIsFragmentedAndOldDataIsEvictedDuringPlayback() {
        val evictor = StremioStreamCache.BudgetEvictor().apply { maximum = 2L * fragment }
        val cache = SimpleCache(temporary.newFolder(), evictor, StandaloneDatabaseProvider(RuntimeEnvironment.getApplication()))
        try {
            fill(cache)
            assertEquals(2L * fragment, cache.cacheSpace)
            assertEquals(0, cache.getCachedBytes(uri.toString(), 0, fragment.toLong()))
            assertEquals(fragment.toLong(), cache.getCachedBytes(uri.toString(), 2L * fragment, fragment.toLong()))
        } finally { cache.release() }
    }

    @Test fun lowStorageEvictsOldSpansAndDoesNotRemoveOneBeingHandedToAReader() {
        val evictor = StremioStreamCache.BudgetEvictor().apply { maximum = 4L * fragment }
        val cache = SimpleCache(temporary.newFolder(), evictor, StandaloneDatabaseProvider(RuntimeEnvironment.getApplication()))
        try {
            fill(cache)
            val initialSize = cache.cacheSpace
            val total = 20L * 1024 * 1024 * 1024
            val reserve = stremioStorageReserve(total)
            evictor.storageDirectory = object : File(temporary.root.path) {
                override fun getTotalSpace() = total
                override fun getUsableSpace() = reserve - fragment / 2 + initialSize - cache.cacheSpace
            }
            val span = cache.startReadWrite(uri.toString(), 0, fragment.toLong())
            assertTrue(span.isCached)
            assertTrue(span.file!!.exists())
            assertEquals(initialSize, cache.cacheSpace)
            evictor.trim(cache)
            assertEquals(initialSize - fragment, cache.cacheSpace)
        } finally { cache.release() }
    }

    @Test fun completionDefersSegmentDeletionUntilLastCloseAndIsolatesOtherVideos() {
        val cache = SimpleCache(temporary.newFolder(), StremioStreamCache.BudgetEvictor(),
            StandaloneDatabaseProvider(RuntimeEnvironment.getApplication()))
        try {
            val watched = StremioStreamCache.VideoScope(cache, "episode1", uri.toString())
            val replay = StremioStreamCache.VideoScope(cache, "episode1", uri.toString())
            val other = StremioStreamCache.VideoScope(cache, "episode2", uri.toString())
            fun source(video: StremioStreamCache.VideoScope, segment: String): DataSource {
                val factory = CacheDataSource.Factory().setCache(cache).setCacheKeyFactory(video)
                    .setUpstreamDataSourceFactory { ByteArrayDataSource(byteArrayOf(42)) }
                return FragmentedCacheDataSource.Factory(factory, video).createDataSource().apply {
                    open(DataSpec(Uri.parse("${this@StremioStreamCacheTest.uri}/$segment")))
                    assertEquals(1, read(ByteArray(1), 0, 1))
                }
            }
            source(other, "a").close()
            source(watched, "a").close()
            source(watched, "b").close()
            val first = source(replay, "a")
            val last = source(replay, "b")
            watched.completed()
            first.close()
            assertEquals(3L, cache.cacheSpace)
            last.close()
            assertEquals(1L, cache.cacheSpace)
            assertTrue(cache.isCached(other.buildCacheKey(DataSpec(Uri.parse("$uri/a"))), 0, 1))
            other.completed()
            assertEquals(0L, cache.cacheSpace)
        } finally { cache.release() }
    }

    @Test fun openingTheSameVideoWaitsForDeletionButOtherVideosCanOpen() {
        val database = StandaloneDatabaseProvider(RuntimeEnvironment.getApplication())
        val underlying = SimpleCache(temporary.newFolder(), StremioStreamCache.BudgetEvictor(), database)
        val removing = CountDownLatch(1)
        val finishDeletion = CountDownLatch(1)
        val opening = CountDownLatch(1)
        val workers = Executors.newFixedThreadPool(3)
        lateinit var key: String
        val cache = object : Cache by underlying {
            override fun getKeys() = mutableSetOf(key)
            override fun removeResource(key: String) {
                removing.countDown()
                check(finishDeletion.await(5, TimeUnit.SECONDS))
            }
        }
        try {
            val watched = StremioStreamCache.VideoScope(cache, "episode1", uri.toString())
            val replay = StremioStreamCache.VideoScope(cache, "episode1", uri.toString())
            val other = StremioStreamCache.VideoScope(cache, "episode2", uri.toString())
            key = watched.buildCacheKey(DataSpec(uri))
            val cleanup = workers.submit { watched.completed() }
            assertTrue(removing.await(5, TimeUnit.SECONDS))
            val reopen = workers.submit {
                opening.countDown()
                replay.acquire()
                replay.release()
            }
            assertTrue(opening.await(5, TimeUnit.SECONDS))
            workers.submit {
                other.acquire()
                other.release()
            }.get(5, TimeUnit.SECONDS)
            assertThrows(TimeoutException::class.java) { reopen.get(250, TimeUnit.MILLISECONDS) }
            finishDeletion.countDown()
            cleanup.get(5, TimeUnit.SECONDS)
            reopen.get(5, TimeUnit.SECONDS)
        } finally {
            finishDeletion.countDown()
            workers.shutdownNow()
            workers.awaitTermination(5, TimeUnit.SECONDS)
            underlying.release()
            database.close()
        }
    }

    @Test fun storageReserveAndOverflowSafeBudget() {
        val gib = 1024L * 1024 * 1024
        assertEquals(0L, stremioStorageReserve(0))
        assertEquals(gib / 10, stremioStorageReserve(gib))
        assertEquals(512L * 1024 * 1024, stremioStorageReserve(10 * gib))
        assertEquals(2 * gib, stremioStorageReserve(100 * gib))
        assertFalse(stremioCacheNeedsEviction(1, 10, 2, 12, 10))
        assertTrue(stremioCacheNeedsEviction(1, 10, 3, 12, 10))
        assertTrue(stremioCacheNeedsEviction(9, 10, Long.MAX_VALUE, -1, 0))
        assertFalse(stremioCacheNeedsEviction(9, 10, 1, -1, 0))
    }
}
