package de.mm20.launcher2.ui.media.music

import de.mm20.launcher2.comms.media.Lyrics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class MusicLyricsLoaderTest {
    @Test fun differentAlbumsAndDurationsRequestTheirOwnLyrics() = runBlocking {
        val requests = mutableListOf<MusicLyricsRequest>()
        val loader = MusicLyricsLoader(this) { request ->
            requests += request
            Lyrics(emptyList(), request.album + ":" + request.durationSeconds)
        }
        val first = MusicLyricsRequest("Artist", "Song", "Studio", 180)
        loader.select(first)
        yield()
        loader.select(first)
        yield()
        loader.select(first.copy(album = "Live"))
        yield()
        loader.select(first.copy(album = "Live", durationSeconds = 200))
        yield()
        assertEquals(3, requests.size)
        assertEquals("Live:200", loader.lyrics.value?.plain)
    }

    @Test fun aLateLookupCannotReplaceTheNewTrackOrAnEmptyQueue() = runBlocking {
        val pending = CompletableDeferred<Unit>()
        val first = MusicLyricsRequest("Artist", "Old", "Album", 120)
        val second = first.copy(title = "New")
        val loader = MusicLyricsLoader(this) { request ->
            if (request == first) withContext(NonCancellable) { pending.await() }
            Lyrics(emptyList(), request.title)
        }
        loader.select(first)
        yield()
        loader.select(second)
        yield()
        assertEquals("New", loader.lyrics.value?.plain)
        loader.select(null)
        pending.complete(Unit)
        yield()
        assertNull(loader.lyrics.value)
    }
}
