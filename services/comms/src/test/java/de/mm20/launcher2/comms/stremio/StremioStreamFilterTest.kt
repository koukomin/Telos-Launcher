package de.mm20.launcher2.comms.stremio

import org.junit.Assert.*
import org.junit.Test

class StremioStreamFilterTest {
    private fun stream(name: String, bytes: Long? = null) = StreamItem("source", name = name, url = "https://example.com/video", sizeBytes = bytes)
    @Test fun knownResolutionIsFilteredButUnknownRemainsAvailable() {
        val hd = stream("Movie 1080p")
        val unknown = stream("Movie")
        assertEquals(listOf(hd, unknown), StremioStreamFilter.apply(listOf(stream("Movie 720p"), hd, unknown), StremioPlaybackSettings(resolution = 1080)))
    }
    @Test fun sizeUsesLongMetadataAndScreenersAreOptional() {
        val normal = stream("Movie 1080p", 2L * 1024 * 1024 * 1024)
        val largeHd = stream("Movie 1080p 20 GB")
        val screener = stream("Movie HDCAM")
        val streams = listOf(normal, screener, largeHd)
        assertEquals(listOf(normal), StremioStreamFilter.apply(streams, StremioPlaybackSettings(maxSizeGb = 5, hideScreeners = true)))
        assertEquals(listOf(normal, largeHd, screener), StremioStreamFilter.apply(streams, StremioPlaybackSettings()))
    }
    @Test fun manualBrowsingFallsBackButAutoplayDoesNotIgnorePreferences() {
        val streams = listOf(stream("Movie 720p"))
        val settings = StremioPlaybackSettings(resolution = 1080)
        assertEquals(streams, StremioStreamFilter.apply(streams, settings))
        assertTrue(StremioStreamFilter.apply(streams, settings, fallback = false).isEmpty())
    }
    @Test fun tsContainerDoesNotMakeALegitimateStreamAScreener() {
        val streams = listOf(stream("Documentary 1080p.ts"))
        assertEquals(streams, StremioStreamFilter.apply(streams, StremioPlaybackSettings(hideScreeners = true), fallback = false))
    }
    @Test fun sortsByResolutionAndSeeders() {
        val s1080p_100 = StreamItem("a", name = "Movie 1080p", description = "👥 100 seeders", url = "https://a.com/1")
        val s1080p_500 = StreamItem("a", name = "Movie 1080p", description = "👥 500 seeders", url = "https://a.com/2")
        val s720p_1000 = StreamItem("a", name = "Movie 720p", description = "👥 1000 seeders", url = "https://a.com/3")
        val sorted = StremioStreamFilter.sortStreams(listOf(s720p_1000, s1080p_100, s1080p_500))
        assertEquals(listOf(s1080p_500, s1080p_100, s720p_1000), sorted)
    }
}
