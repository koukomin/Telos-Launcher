package de.mm20.launcher2.ui.media.akou

import de.mm20.launcher2.comms.akou.RecognizedSong
import de.mm20.launcher2.comms.youtube.YouTubeEntry
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AkouSongSearchTest {
    private val first = RecognizedSong("First", "Artist", "Album", 1)
    private val second = RecognizedSong("Second", "Artist", "Album", 2)
    private val hit = YouTubeEntry("https://example.test/video", "Title", "Artist", null, 20)

    @Test
    fun pendingSearchSurvivesNewObserverAndStartsPlaybackOnce() = runBlocking {
        val result = CompletableDeferred<List<YouTubeEntry>>()
        val state = AkouSongSearch(this)
        val played = mutableListOf<YouTubeEntry>()
        state.play(first, { result.await() }) { entry, _ -> played += entry }
        yield()
        val recreatedScreenState = state
        assertTrue(recreatedScreenState.searching)
        result.complete(listOf(hit))
        yield()
        assertEquals(listOf(hit), played)
        assertEquals(hit.url, recreatedScreenState.selectedUrl)
        assertFalse(recreatedScreenState.searching)
    }

    @Test
    fun leavingPreventsLateNonCancellableSearchFromStartingPlayback() = runBlocking {
        val result = CompletableDeferred<List<YouTubeEntry>>()
        val state = AkouSongSearch(this)
        val played = mutableListOf<YouTubeEntry>()
        state.play(first, { withContext(NonCancellable) { result.await() } }) { entry, _ -> played += entry }
        yield()
        state.cancel()
        result.complete(listOf(hit))
        yield()
        assertTrue(played.isEmpty())
        assertNull(state.selectedUrl)
        assertFalse(state.searching)
    }

    @Test
    fun olderSearchCannotReplaceNewSong() = runBlocking {
        val oldResult = CompletableDeferred<List<YouTubeEntry>>()
        val state = AkouSongSearch(this)
        val played = mutableListOf<YouTubeEntry>()
        state.play(first, { withContext(NonCancellable) { oldResult.await() } }) { entry, _ -> played += entry }
        yield()
        state.play(second, { listOf(hit) }) { entry, _ -> played += entry }
        yield()
        oldResult.complete(listOf(hit.copy(url = "old")))
        yield()
        assertEquals(second, state.selectedSong)
        assertEquals(listOf(hit), played)
        assertEquals(hit.url, state.selectedUrl)
    }

    @Test
    fun emptyResultsAreVisibleAndDoNotStartPlayback() = runBlocking {
        val state = AkouSongSearch(this)
        state.play(first, { emptyList() }) { _, _ -> error("unexpected playback") }
        yield()
        assertEquals(I18nR.string.od_no_results, state.error)
        assertFalse(state.searching)
    }
}
