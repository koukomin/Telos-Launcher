package de.mm20.launcher2.ui.media.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAccessPolicyTest {
    @Test fun protectedSourcesStayHiddenUntilSettingsLoad() {
        val tab = "media_stremio"
        val app = "telos_stremio_app"
        assertFalse(canUseMediaSource(null, emptySet(), emptySet(), tab, app))
        assertFalse(canUseMediaSource(false, null, emptySet(), tab, app))
        assertFalse(canUseMediaSource(false, emptySet(), null, tab, app))
        assertFalse(canUseMediaSource(true, setOf(tab), emptySet(), tab, app))
        assertFalse(canUseMediaSource(true, emptySet(), setOf(app), tab, app))
        assertFalse(canUseMediaSource(true, emptySet(), setOf("$app://stremio"), tab, app))
        assertTrue(canUseMediaSource(false, setOf(tab), setOf(app), tab, app))
        assertTrue(canUseMediaSource(true, emptySet(), emptySet(), tab, app))
        assertTrue(canUseMediaSource(true, setOf("media_video"), setOf("telos_video_app"), tab, app))
    }
}
