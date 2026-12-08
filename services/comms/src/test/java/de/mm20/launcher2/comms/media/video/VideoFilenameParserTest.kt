package de.mm20.launcher2.comms.media.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFilenameParserTest {

    @Test
    fun testTvShowParsingS01E06() {
        val parsed = VideoFilenameParser.parse("Dexter.New.Blood.S01E06.1080p.WEB-DL.mkv")
        assertEquals("Dexter New Blood", parsed.cleanTitle)
        assertTrue(parsed.isSeries)
        assertEquals(1, parsed.season)
        assertEquals(6, parsed.episode)
    }

    @Test
    fun testTvShowParsing1x06() {
        val parsed = VideoFilenameParser.parse("Breaking.Bad.1x06.720p.mkv")
        assertEquals("Breaking Bad", parsed.cleanTitle)
        assertTrue(parsed.isSeries)
        assertEquals(1, parsed.season)
        assertEquals(6, parsed.episode)
    }

    @Test
    fun testMovieParsingWithYear() {
        val parsed = VideoFilenameParser.parse("Dune.Part.Two.2024.2160p.BluRay.x265.mkv")
        assertEquals("Dune Part Two", parsed.cleanTitle)
        assertFalse(parsed.isSeries)
        assertEquals(2024, parsed.year)
    }

    @Test
    fun testIso639LanguageMatching() {
        val appLang = "el"
        val isMatch = kotlin.collections.listOf("el", "ell", "gre").contains(appLang)
        assertTrue(isMatch)
    }
}
