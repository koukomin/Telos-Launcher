package de.mm20.launcher2.ui.media.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetrolistMusicToolsTest {

    @Test
    fun parseLrcLyrics_andActiveLineLookup() {
        val lrc = """
            [00:05.50] First line
            [00:12.00] Second line
            [01:02.250] Third line
        """.trimIndent()
        val lines = MetrolistMusicTools.parseLrcLyrics(lrc)
        assertEquals(3, lines.size)
        assertEquals(5_500L, lines[0].timestampMs)
        assertEquals("First line", lines[0].text)
        assertEquals(62_250L, lines[2].timestampMs)

        assertEquals(-1, MetrolistMusicTools.activeLyricIndex(lines, 1_000L))
        assertEquals(0, MetrolistMusicTools.activeLyricIndex(lines, 8_000L))
        assertEquals(2, MetrolistMusicTools.activeLyricIndex(lines, 70_000L))
    }

    @Test
    fun isExternalMusicServiceUrl_detectsSpotifyAndAppleMusic() {
        assertTrue(MetrolistMusicTools.isExternalMusicServiceUrl("https://open.spotify.com/track/123"))
        assertTrue(MetrolistMusicTools.isExternalMusicServiceUrl("https://music.apple.com/gr/album/abc"))
        assertFalse(MetrolistMusicTools.isExternalMusicServiceUrl("https://example.com/test"))
    }
}
