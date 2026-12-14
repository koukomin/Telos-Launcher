package de.mm20.launcher2.comms.akou

import android.content.Context
import android.os.Looper
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
class AkouHistoryTest {
    private val context: Context get() = RuntimeEnvironment.getApplication().applicationContext
    private fun song(title: String, at: Long) = RecognizedSong(title, "Artist", "Album", at)

    @Before fun reset() {
        context.getSharedPreferences("akou_recognition", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun lateMetadataCannotRestoreRemovedEntriesOrRemoveNewOnes() {
        val history = AkouHistory(context)
        val old = song("Old", 1)
        val newer = song("New", 2)
        history.add(old)
        val lookup = history.read().map { it.copy(coverUrl = "https://example.test/cover", year = "2020") }
        history.add(newer)
        history.remove(old)
        assertEquals(listOf(newer), history.mergeMetadata(lookup))
        assertEquals(listOf(newer), history.read())
        history.clear()
        assertTrue(history.mergeMetadata(lookup).isEmpty())
        assertTrue(history.read().isEmpty())
    }

    @Test fun metadataMergeKeepsNewerValuesAndFillsOnlyBlanks() {
        val history = AkouHistory(context)
        val original = song("Song", 1)
        history.add(original)
        val staleLookup = original.copy(coverUrl = "https://example.test/old", year = "2020")
        history.replaceAll(listOf(original.copy(coverUrl = "https://example.test/new")))
        val merged = history.mergeMetadata(listOf(staleLookup)).single()
        assertEquals("https://example.test/new", merged.coverUrl)
        assertEquals("2020", merged.year)
    }

    @Test fun concurrentAddsFromDifferentHistoryInstancesAreNotLost() {
        val first = AkouHistory(context)
        val second = AkouHistory(context)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val a = pool.submit { start.await(); repeat(25) { first.add(song("A$it", it.toLong())) } }
            val b = pool.submit { start.await(); repeat(25) { second.add(song("B$it", (100 + it).toLong())) } }
            start.countDown()
            a.get(10, TimeUnit.SECONDS)
            b.get(10, TimeUnit.SECONDS)
            assertEquals(50, first.read().size)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun observersReceiveTheCurrentHistoryAfterAWrite() = runBlocking {
        val history = AkouHistory(context)
        val seen = mutableListOf<List<RecognizedSong>>()
        val initial = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            history.changes().take(2).collect {
                seen += history.read()
                initial.complete(Unit)
            }
        }
        withTimeout(5_000) { initial.await() }
        val added = song("Song", 1)
        history.add(added)
        shadowOf(Looper.getMainLooper()).idle()
        withTimeout(5_000) { job.join() }
        assertEquals(emptyList<RecognizedSong>(), seen.first())
        assertEquals(listOf(added), seen.last())
    }
}
