package de.mm20.launcher2.comms.scrobble

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ScrobbleQueueConcurrencyTest {
    private val context: Context get() = RuntimeEnvironment.getApplication().applicationContext
    private fun track(title: String) = ScrobbleTrack("Artist", title, "Album", 180, 100)

    @Before fun clear() {
        context.getSharedPreferences("scrobble", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun enqueueDuringFlushIsPreserved() {
        Scrobblers.enqueue(context, "fake", track("old"))
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val service = ScrobbleService("fake", {}, { entered.countDown(); check(resume.await(5, TimeUnit.SECONDS)) })
        val executor = Executors.newSingleThreadExecutor()
        try {
            val result = executor.submit<Set<String>> { ScrobbleSender.flush(context, listOf(service)) }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            Scrobblers.enqueue(context, "fake", track("new"))
            resume.countDown()
            assertTrue(result.get(5, TimeUnit.SECONDS).isEmpty())
            val remaining = Scrobblers.queue(context)
            assertEquals(1, remaining.length())
            assertEquals("new", remaining.getJSONObject(0).getString("t"))
        } finally {
            resume.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun clearDuringFlushDoesNotRestoreOrSendTheRemainingOldEntries() {
        Scrobblers.enqueue(context, "fake", track("first"))
        Scrobblers.enqueue(context, "fake", track("second"))
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val sent = mutableListOf<String>()
        val service = ScrobbleService("fake", {}, {
            sent += it.title
            entered.countDown()
            check(resume.await(5, TimeUnit.SECONDS))
        })
        val executor = Executors.newSingleThreadExecutor()
        try {
            val result = executor.submit<Set<String>> { ScrobbleSender.flush(context, listOf(service)) }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            Scrobblers.clearQueue(context)
            Scrobblers.enqueue(context, "fake", track("new"))
            resume.countDown()
            assertTrue(result.get(5, TimeUnit.SECONDS).isEmpty())
            assertEquals(listOf("first"), sent)
            val remaining = Scrobblers.queue(context)
            assertEquals(1, remaining.length())
            assertEquals("new", remaining.getJSONObject(0).getString("t"))
        } finally {
            resume.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun legacyEntriesAreIdentifiedAndRemainQueuedOnFailure() {
        val legacy = JSONArray().put(JSONObject().put("s", "fake").put("a", "Artist").put("t", "old").put("b", "Album").put("l", 180).put("ts", 100))
        Scrobblers.setQueue(context, legacy)
        val failing = ScrobbleService("fake", {}, { error("offline") })
        assertEquals(setOf("fake"), ScrobbleSender.flush(context, listOf(failing)))
        val saved = Scrobblers.queue(context)
        assertEquals(1, saved.length())
        assertEquals("old", saved.getJSONObject(0).getString("t"))
        assertTrue(saved.getJSONObject(0).getString("id").isNotBlank())
    }

    @Test fun simultaneousFlushesDoNotSendTheSameEntryTwice() {
        Scrobblers.enqueue(context, "fake", track("old"))
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        var sent = 0
        val service = ScrobbleService("fake", {}, { sent++; entered.countDown(); check(resume.await(5, TimeUnit.SECONDS)) })
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit<Set<String>> { ScrobbleSender.flush(context, listOf(service)) }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val second = executor.submit<Set<String>> { ScrobbleSender.flush(context, listOf(service)) }
            resume.countDown()
            first.get(5, TimeUnit.SECONDS)
            second.get(5, TimeUnit.SECONDS)
            assertEquals(1, sent)
            assertEquals(0, Scrobblers.queue(context).length())
        } finally {
            resume.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun unreadableQueueBlocksNewerSubmissionsAndIsPreserved() {
        val prefs = context.getSharedPreferences("scrobble", Context.MODE_PRIVATE)
        val raw = "synthetic-unreadable-ciphertext"
        prefs.edit().putString("queue", raw).commit()
        var sent = 0
        val service = ScrobbleService("fake", {}, { sent++ })
        assertEquals(setOf("fake"), ScrobbleSender.flush(context, listOf(service)))
        assertEquals(0, sent)
        Scrobblers.enqueue(context, "fake", track("new"))
        assertEquals(raw, prefs.all.filterKeys { it.startsWith("queue_unreadable_") }.values.single())
        assertEquals("new", Scrobblers.queue(context).getJSONObject(0).getString("t"))
        assertTrue(Scrobblers.hasUnavailableQueue(context))
    }

    @Test fun turningTheSourceOffDuringRetryLeavesLaterEntriesQueued() {
        Scrobblers.enqueue(context, "fake", track("first"))
        Scrobblers.enqueue(context, "fake", track("second"))
        var enabled = true
        val sent = mutableListOf<String>()
        val service = ScrobbleService("fake", {}, { sent += it.title; enabled = false })
        ScrobbleSender.flush(context, listOf(service), continueSending = { enabled })
        assertEquals(listOf("first"), sent)
        val remaining = Scrobblers.queue(context)
        assertEquals(1, remaining.length())
        assertEquals("second", remaining.getJSONObject(0).getString("t"))
    }

    @Test fun turningAServiceOffDuringRetryLeavesItsLaterEntriesQueued() {
        Scrobblers.enqueue(context, "first-service", track("first"))
        Scrobblers.enqueue(context, "first-service", track("second"))
        Scrobblers.enqueue(context, "other-service", track("third"))
        var enabled = true
        val sent = mutableListOf<String>()
        val first = ScrobbleService("first-service", {}, { sent += it.title; enabled = false })
        val other = ScrobbleService("other-service", {}, { sent += it.title })
        ScrobbleSender.flush(context, listOf(first, other), serviceEnabled = { it != "first-service" || enabled })
        assertEquals(listOf("first", "third"), sent)
        val remaining = Scrobblers.queue(context)
        assertEquals(1, remaining.length())
        assertEquals("second", remaining.getJSONObject(0).getString("t"))
    }

    @Test fun retriesKeepTheirPlayerAndLegacyEntriesKeepTheMusicDefault() {
        val legacy = JSONArray().put(JSONObject().put("s", "fake").put("a", "Artist").put("t", "old").put("b", "Album").put("l", 180).put("ts", 100))
        Scrobblers.setQueue(context, legacy)
        Scrobblers.enqueue(context, "fake", track("radio").copy(player = "Telos Radio"))
        Scrobblers.enqueue(context, "fake", track("youtube").copy(player = "Telos YouTube Music"))
        val received = mutableListOf<ScrobbleTrack>()
        val service = ScrobbleService("fake", {}, { received += it })
        assertTrue(ScrobbleSender.flush(context, listOf(service)).isEmpty())
        assertEquals(listOf("Telos Music", "Telos Radio", "Telos YouTube Music"), received.map { it.player })
        assertEquals(0, Scrobblers.queue(context).length())
    }
}
