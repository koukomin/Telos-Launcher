package de.mm20.launcher2.comms.media.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackCreditsTest {
    @Test
    fun creditsStopAtTheNextChapterToPreservePostCreditsScenes() {
        val chapters = listOf(
            VideoChapter("End credits", 90_000, 120_000),
            VideoChapter("Final scene", 110_000, 120_000),
        )
        assertNull(PlaybackCredits.action(120_000, 89_000, true, chapters))
        assertEquals(CreditsSkip(110_000, true), PlaybackCredits.action(120_000, 90_000, true, chapters))
        assertNull(PlaybackCredits.action(120_000, 114_000, true, chapters))
    }

    @Test
    fun unmarkedVideosOnlyOfferTheManualEndActionNearTheTail() {
        assertNull(PlaybackCredits.action(100_000, 89_999, true))
        assertEquals(CreditsSkip(100_000, false), PlaybackCredits.action(100_000, 90_000, true))
        assertNull(PlaybackCredits.action(100_000, 90_000, false))
        assertNull(PlaybackCredits.action(100_000, 100_000, true))
    }

    @Test
    fun ignoresMisleadingEarlyChapterTitles() {
        val chapters = listOf(VideoChapter("Credits", 0, 20_000))
        assertNull(PlaybackCredits.action(120_000, 10_000, true, chapters))
        assertEquals(CreditsSkip(120_000, false), PlaybackCredits.action(120_000, 110_000, true, chapters))
    }
}
