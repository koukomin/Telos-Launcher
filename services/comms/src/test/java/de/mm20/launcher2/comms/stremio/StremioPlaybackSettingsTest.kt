package de.mm20.launcher2.comms.stremio

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class StremioPlaybackSettingsTest {
    @Test fun orderedLanguageFallbacksAreDistinctAndOptional() {
        assertEquals(listOf("el", "en"), StremioPlaybackSettings(audio = "el", audioFallback = "en").audioLanguages)
        assertEquals(listOf("el"), StremioPlaybackSettings(audio = "el", audioFallback = "el").audioLanguages)
        assertTrue(StremioPlaybackSettings(audio = "", audioFallback = "").audioLanguages.isEmpty())
        assertEquals(listOf("en"), StremioPlaybackSettings(audio = "", audioFallback = "en").audioLanguages)
        assertTrue(StremioPlaybackSettings(audio = StremioPlaybackSettings.AUDIO_MEDIA_DEFAULT, audioFallback = "en").audioLanguages.isEmpty())
    }
    @Test fun noneSubtitlesCannotBeReenabledBySecondaryLanguage() {
        assertTrue(StremioPlaybackSettings(subtitles = "", subtitleFallback = "en").subtitleLanguages.isEmpty())
        assertEquals(listOf("el"), StremioPlaybackSettings(subtitles = "el", subtitleFallback = "").subtitleLanguages)
    }
    @Test fun savedMediaDefaultIsRestoredWithoutChangingLegacyAudioChoices() {
        val settings = StremioPlaybackSettings.fromJson(JSONObject().put("audio", StremioPlaybackSettings.AUDIO_MEDIA_DEFAULT).put("audioFallback", "en"))
        assertEquals(StremioPlaybackSettings.AUDIO_MEDIA_DEFAULT, settings.audio)
        assertTrue(settings.audioLanguages.isEmpty())
        val legacy = StremioPlaybackSettings.fromJson(JSONObject().put("audio", "").put("audioFallback", "en"))
        assertEquals(listOf("en"), legacy.audioLanguages)
        assertEquals("en", StremioPlaybackSettings.fromJson(JSONObject().put("audioFallback", StremioPlaybackSettings.AUDIO_MEDIA_DEFAULT)).audioFallback)
    }
    @Test fun cacheBudgetUsesLongBytes() {
        assertEquals(20L * 1024 * 1024 * 1024, StremioPlaybackSettings(cacheGb = 20).cacheBytes)
        assertEquals(listOf(1, 2, 5, 10, 20), StremioPlaybackSettings.cacheChoices)
    }
    @Test fun libraryEpisodeNotificationsDefaultOn() {
        assertTrue(StremioPlaybackSettings().notifyNewEpisodes)
    }
}
