package de.mm20.launcher2.ui.media.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLockAccessTest {
    @Test
    fun `app and current space require only one authentication`() {
        val apps = setOf("media")
        val tabs = setOf("media_music", "media_video")
        val initial = MediaUnlocks()
        assertTrue(mediaNeedsUnlock(apps, tabs, "music", initial))
        val music = initial.authorize("music")
        assertFalse(mediaNeedsUnlock(apps, tabs, "music", music))
        assertTrue(mediaNeedsUnlock(apps, tabs, "video", music))
        assertFalse(mediaNeedsUnlock(apps, tabs, "video", music.authorize("video")))
    }

    @Test
    fun `individual spaces are protected without an app lock`() {
        val tabs = setOf("media_stremio", "media_tv", "media_radio")
        for (space in listOf("stremio", "tv", "radio")) {
            assertTrue(mediaNeedsUnlock(emptySet(), tabs, space, MediaUnlocks()))
        }
        assertFalse(mediaNeedsUnlock(emptySet(), tabs, "music", MediaUnlocks()))
    }

    @Test
    fun `a new session loses previous authorization`() {
        assertFalse(mediaNeedsUnlock(setOf("media"), emptySet(), "music", MediaUnlocks().authorize("music")))
        assertTrue(mediaNeedsUnlock(setOf("media"), emptySet(), "music", MediaUnlocks()))
    }
}
