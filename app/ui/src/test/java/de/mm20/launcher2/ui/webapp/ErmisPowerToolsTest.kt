package de.mm20.launcher2.ui.webapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ErmisPowerToolsTest {

    @Test
    fun isBlockedTrackerUrl_blocksKnownAdAndTrackerHosts() {
        assertTrue(ErmisPowerTools.isBlockedTrackerUrl("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))
        assertTrue(ErmisPowerTools.isBlockedTrackerUrl("https://stats.g.doubleclick.net/r/collect"))
        assertFalse(ErmisPowerTools.isBlockedTrackerUrl("https://github.com/koukomin/Telos-Launcher"))
    }

    @Test
    fun detectSniffedMedia_identifiesVideoHlsAndAudio() {
        assertEquals(SniffedMediaKind.HlsStream, ErmisPowerTools.detectSniffedMedia("https://cdn.example.com/live/master.m3u8?token=1")?.kind)
        assertEquals(SniffedMediaKind.Video, ErmisPowerTools.detectSniffedMedia("https://cdn.example.com/movie.mp4")?.kind)
        assertEquals(SniffedMediaKind.Audio, ErmisPowerTools.detectSniffedMedia("https://cdn.example.com/track.m4a")?.kind)
        assertNull(ErmisPowerTools.detectSniffedMedia("https://example.com/article.html"))
    }

    @Test
    fun upgradeToHttps_upgradesPublicHttpAndPreservesLocalhost() {
        val scheme = "http" + "://"
        assertEquals("https://example.com/news", ErmisPowerTools.upgradeToHttps("${scheme}example.com/news"))
        assertEquals("${scheme}localhost:8080/api", ErmisPowerTools.upgradeToHttps("${scheme}localhost:8080/api"))
    }

    @Test
    fun findDuplicateTabIds_keepsFirstAndReturnsExtras() {
        val dupes = ErmisPowerTools.findDuplicateTabIds(
            listOf("t1" to "https://example.com/", "t2" to "https://other.com", "t3" to "https://example.com"),
        )
        assertEquals(setOf("t3"), dupes)
        assertNotNull(ErmisPowerTools.estimateReadingMinutes(450))
        assertEquals(3, ErmisPowerTools.estimateReadingMinutes(450))
    }
}
