package de.mm20.launcher2.ui.media.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubePowerPreferencesTest {

    @Test
    fun formatLikeRatio_computesApprovalPercent() {
        assertEquals(90, YouTubePowerPreferences.formatLikeRatio(900L, 100L))
        assertEquals(100, YouTubePowerPreferences.formatLikeRatio(0L, 0L))
    }

    @Test
    fun newPipeSubscriptions_exportAndImportRoundTrip() {
        val subs = listOf(
            LocalYouTubeSubscription("UC123", "Tech Channel", "https://www.youtube.com/channel/UC123"),
            LocalYouTubeSubscription("UC456", "Music Live", "https://www.youtube.com/channel/UC456"),
        )
        val json = YouTubePowerPreferences.exportSubscriptionsNewPipeJson(subs)
        val parsed = YouTubePowerPreferences.importSubscriptionsNewPipeJson(json)
        assertEquals(2, parsed.size)
        assertEquals("Tech Channel", parsed[0].name)
        assertEquals("UC123", parsed[0].channelId)
        assertTrue(parsed[1].url.endsWith("UC456"))
    }
}
