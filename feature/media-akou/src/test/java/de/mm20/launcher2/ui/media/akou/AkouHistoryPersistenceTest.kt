package de.mm20.launcher2.ui.media.akou

import android.app.Application
import android.content.Context
import de.mm20.launcher2.comms.akou.AkouHistory
import de.mm20.launcher2.comms.akou.RecognizedSong
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class AkouHistoryPersistenceTest {
    @Test fun migratedFavoriteAndUndoPersistAcrossHistoryInstances() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("akou_recognition", Context.MODE_PRIVATE).edit().clear()
            .putString("history", """[{"title":"Μπαταρία","artist":"Τρύπες","album":"Album","at":1}]""")
            .commit()
        val history = AkouHistory(context)
        val legacy = history.read().single()
        assertFalse(legacy.pinned)
        assertNull(legacy.resolvedUrl)
        history.setPinned(legacy, true)
        history.resolveTrack(legacy, "https://youtu.be/abcdefghijk")
        val reopened = AkouHistory(context).read().single()
        assertTrue(reopened.pinned)
        assertEquals("https://music.youtube.com/watch?v=abcdefghijk", reopened.resolvedUrl)
        history.remove(reopened)
        assertTrue(AkouHistory(context).read().isEmpty())
        history.restore(reopened)
        assertEquals(listOf(reopened), AkouHistory(context).read())
        history.clear()
        assertTrue(AkouHistory(context).read().isEmpty())
    }

    @Test fun delayedArtworkDoesNotRestoreDeletedHistoryOrLosePinAndLink() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("akou_recognition", Context.MODE_PRIVATE).edit().clear().commit()
        val history = AkouHistory(context)
        val old = RecognizedSong("Old", "Artist", "", 1L)
        val keep = RecognizedSong("Keep", "Artist", "", 2L)
        history.add(old)
        history.add(keep)
        val previous = history.read().map { it.copy(coverUrl = "https://example.com/art", year = "2024") }
        history.remove(old)
        history.setPinned(keep, true)
        history.resolveTrack(keep, "https://youtu.be/abcdefghijk")
        history.mergeArtwork(previous)
        val after = AkouHistory(context).read().single()
        assertEquals(keep.title, after.title)
        assertTrue(after.pinned)
        assertEquals("https://music.youtube.com/watch?v=abcdefghijk", after.resolvedUrl)
        assertEquals("2024", after.year)
    }
}
