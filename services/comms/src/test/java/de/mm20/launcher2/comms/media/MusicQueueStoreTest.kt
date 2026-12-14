package de.mm20.launcher2.comms.media

import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class MusicQueueStoreTest {
    @Test fun fullQueueRoundTripsAndAStoppedQueueIsNotResurrected() {
        val context = RuntimeEnvironment.getApplication().applicationContext
        reset(context)
        val items = (0 until 2_001).map { i ->
            MediaItem.Builder().setUri("content://audio/$i").setMediaId("$i")
                .setMediaMetadata(MediaMetadata.Builder().setTitle("Track $i").build()).build()
        }
        MusicQueueStore.save(context, CapturedMusicQueue(items, 1_501, 67_890, true, 2))
        val restored = load(context)!!
        assertEquals(2_001, restored.items.size)
        assertEquals(1_501, restored.currentIndex)
        assertEquals("1501", restored.items[restored.currentIndex].mediaId)
        assertEquals(67_890L, restored.position)
        assertTrue(restored.shuffle)
        assertEquals(2, restored.repeat)

        // A newer full file wins if only the legacy generation is older.
        context.getSharedPreferences(MusicQueueStore.PREFS, Context.MODE_PRIVATE).edit()
            .putLong(MusicQueueStore.VERSION_KEY, 0).commit()
        val fromFile = load(context)!!
        assertEquals(2_001, fromFile.items.size)
        assertEquals("1501", fromFile.items[fromFile.currentIndex].mediaId)

        MusicQueueStore.save(context, CapturedMusicQueue(emptyList(), -1, 0, false, 0))
        assertTrue(load(context)!!.items.isEmpty())
    }

    @Test fun failedFullWriteDoesNotRestoreAnOlderFullQueue() {
        val context = RuntimeEnvironment.getApplication().applicationContext
        reset(context)
        val old = MediaItem.Builder().setUri("content://audio/old").setMediaId("old").build()
        MusicQueueStore.save(context, CapturedMusicQueue(listOf(old), 0, 100, false, 0))
        assertEquals("old", load(context)!!.items.single().mediaId)

        val current = MediaItem.Builder().setUri("content://audio/new").setMediaId("new").build()
        val missingUri = MediaItem.Builder().setMediaId("unrestorable").build()
        MusicQueueStore.save(context, CapturedMusicQueue(listOf(current, missingUri), 0, 250, false, 0))
        val fallback = load(context)!!
        assertEquals("new", fallback.items.single().mediaId)
        assertEquals(250L, fallback.position)
    }

    @Test fun loadingAfterRapidSavesReturnsTheLatestQueue() {
        val context = RuntimeEnvironment.getApplication().applicationContext
        reset(context)
        val first = MediaItem.Builder().setUri("content://audio/first").setMediaId("first").build()
        val latest = MediaItem.Builder().setUri("content://audio/latest").setMediaId("latest").build()
        MusicQueueStore.save(context, CapturedMusicQueue(listOf(first), 0, 10, false, 0))
        MusicQueueStore.save(context, CapturedMusicQueue(listOf(latest), 0, 20, true, 1))
        val restored = load(context)!!
        assertEquals("latest", restored.items.single().mediaId)
        assertEquals(20L, restored.position)
        assertTrue(restored.shuffle)
        assertEquals(1, restored.repeat)
    }

    @Test fun stopBarrierWaitsUntilTheFullQueueIsCommitted() {
        val context = RuntimeEnvironment.getApplication().applicationContext
        reset(context)
        val item = MediaItem.Builder().setUri("content://audio/track").setMediaId("track").build()
        MusicQueueStore.save(context, CapturedMusicQueue(listOf(item), 0, 55, false, 0))
        val done = AtomicBoolean(false)
        MusicQueueStore.afterWrites { done.set(true) }
        await(done)
        val file = android.util.AtomicFile(java.io.File(context.filesDir, "music_queue_v1.bin"))
        val stored = file.openRead().use(MusicQueueCodec::read)
        assertEquals("track", stored.tracks[stored.currentIndex].id)
        assertEquals(55L, stored.position)
    }

    @Test fun newerLegacyFallbackWinsIfTheFullFileWasNotCommitted() {
        val context = RuntimeEnvironment.getApplication().applicationContext
        reset(context)
        val first = MediaItem.Builder().setUri("content://audio/old").setMediaId("old").build()
        MusicQueueStore.save(context, CapturedMusicQueue(listOf(first), 0, 100, false, 0))
        assertEquals("old", load(context)!!.items.single().mediaId)
        val prefs = context.getSharedPreferences(MusicQueueStore.PREFS, Context.MODE_PRIVATE)
        val newer = prefs.getLong(MusicQueueStore.VERSION_KEY, 0) + 1
        prefs.edit().putLong(MusicQueueStore.VERSION_KEY, newer)
            .putString("items", """[{"id":"new","uri":"content://audio/new"}]""")
            .putInt("index", 0).putLong("position", 250).commit()
        val restored = load(context)!!
        assertEquals("new", restored.items.single().mediaId)
        assertEquals(250L, restored.position)
    }

    @Test fun anOlderAppChangingLegacyPreferencesDoesNotRestoreAStaleFullQueue() {
        val context = RuntimeEnvironment.getApplication().applicationContext
        reset(context)
        val old = MediaItem.Builder().setUri("content://audio/old").setMediaId("old").build()
        MusicQueueStore.save(context, CapturedMusicQueue(listOf(old), 0, 100, false, 0))
        assertEquals("old", load(context)!!.items.single().mediaId)
        val prefs = context.getSharedPreferences(MusicQueueStore.PREFS, Context.MODE_PRIVATE)
        // Older code updates these keys without knowing about the generation or fingerprint.
        prefs.edit().putString("items", """[{"id":"changed","uri":"content://audio/changed"}]""")
            .putInt("index", 0).putLong("position", 300).commit()
        val restored = load(context)!!
        assertEquals("changed", restored.items.single().mediaId)
        assertEquals(300L, restored.position)
    }

    @Test fun anOlderAppClearingTheQueueDoesNotResurrectTheFullFile() {
        val context = RuntimeEnvironment.getApplication().applicationContext
        reset(context)
        val old = MediaItem.Builder().setUri("content://audio/old").setMediaId("old").build()
        MusicQueueStore.save(context, CapturedMusicQueue(listOf(old), 0, 100, false, 0))
        assertEquals("old", load(context)!!.items.single().mediaId)
        context.getSharedPreferences(MusicQueueStore.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        assertTrue(load(context)!!.items.isEmpty())
    }

    private fun reset(context: Context) {
        context.getSharedPreferences(MusicQueueStore.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        android.util.AtomicFile(java.io.File(context.filesDir, "music_queue_v1.bin")).delete()
    }

    private fun load(context: Context): LoadedMusicQueue? {
        val done = AtomicBoolean(false)
        val result = AtomicReference<LoadedMusicQueue?>()
        MusicQueueStore.load(context) { result.set(it); done.set(true) }
        await(done)
        return result.get()
    }

    private fun await(done: AtomicBoolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (!done.get() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Music queue load timed out", done.get())
    }
}
