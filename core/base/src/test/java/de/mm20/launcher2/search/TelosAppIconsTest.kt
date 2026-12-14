package de.mm20.launcher2.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TelosAppIconsTest {
    private val domains = listOf(
        "telos_camera_app", "telos_phone_app", "telos_contacts_app", "telos_games_app",
        "telos_messages_app", "telos_radio_app", "telos_music_app", "telos_youtube_app",
        "telos_youtube_music_app", "telos_video_app", "telos_photos_app", "telos_viewer_app",
        "telos_files_app", "telos_calculator_app", "telos_voice_recorder_app",
        "telos_screen_recorder_app", "telos_screenshot_app", "telos_notes_app", "telos_ermis_app",
        "telos_calendar_app", "telos_downloads_app", "telos_network_app", "telos_media_app",
        "telos_store_app", "telos_system_app", "telos_apps_app", "telos_trash_app",
        "telos_clock_app", "telos_akou_app", "telos_sync_app", "telos_backup_app",
        "telos_magnifier_app", "telos_flashlight_app", "telos_weather_app", "telos_keyboard_app",
        "telos_keepass_app", "telos_tv_app", "telos_stremio_app", "telos_aether_app", "telos_fit_app",
    )

    @Test
    fun everyFullTileHasAShapeableForeground() {
        for (domain in domains) {
            assertNotNull(domain, TelosAppIcons.forDomain(domain))
            assertNotNull(domain, TelosAppIcons.foreground(domain))
            assertNotNull(domain, VirtualAppAppearance.glyph(domain))
        }
    }

    @Test
    fun accentArgbIsOpaque() {
        val argb = TelosAppAccents.argb("telos_phone_app")
        assertEquals(0xFF, (argb ushr 24) and 0xFF)
    }
}
