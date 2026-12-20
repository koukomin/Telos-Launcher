package de.mm20.launcher2.ui.media.music

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalMusicPlaylistTest {
    @Test
    fun persistedPlaylistRetainsItsOrderAcrossLibraryChanges() {
        val playlist = LocalMusicPlaylist("list-1", "Βόλτα 🎵", listOf("track-3", "track-2", "track-1"))
        val restored = Json.decodeFromString<LocalMusicPlaylist>(Json.encodeToString(playlist))

        assertEquals(playlist, restored)
        assertEquals(listOf("Sunset", "Intro"), restored.availableTracks(mapOf("track-1" to "Intro", "track-3" to "Sunset")))
        assertEquals(listOf("Sunset", "Bridge", "Intro"), restored.availableTracks(
            mapOf("track-1" to "Intro", "track-2" to "Bridge", "track-3" to "Sunset"),
        ))
    }
}
