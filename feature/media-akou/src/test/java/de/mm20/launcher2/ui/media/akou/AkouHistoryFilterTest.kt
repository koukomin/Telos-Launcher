package de.mm20.launcher2.ui.media.akou

import de.mm20.launcher2.comms.akou.RecognizedSong
import de.mm20.launcher2.comms.youtube.YouTubeEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AkouHistoryFilterTest {
    private fun song(title: String, artist: String, album: String = "") =
        RecognizedSong(title = title, artist = artist, album = album, recognizedAt = 1L, coverUrl = "", year = "")

    private val entries = listOf(
        song("Μπαταρία", "Τρύπες", "Κεφάλι γεμάτο χρυσάφι"),
        song("Blue Monday", "New Order", "Power, Corruption & Lies"),
    )

    @Test fun blankQueryReturnsAll() {
        assertEquals(entries, filterAkouHistory(entries, "  "))
    }

    @Test fun tonosInsensitiveGreek() {
        assertEquals(listOf(entries[0]), filterAkouHistory(entries, "μπαταρια"))
        assertEquals(listOf(entries[0]), filterAkouHistory(entries, "τρυπεσ"))
    }

    @Test fun matchesAlbumAndArtistCaseInsensitive() {
        assertEquals(listOf(entries[1]), filterAkouHistory(entries, "NEW ORDER"))
        assertEquals(listOf(entries[1]), filterAkouHistory(entries, "corruption"))
    }

    @Test fun sharingChoosesMatchingTrackNotArbitraryTopResult() {
        val wrongArtist = YouTubeEntry("https://youtu.be/12345678901", "Μπαταρία", "Other artist", null, 180)
        val matching = YouTubeEntry("https://youtu.be/abcdefghijk", "μπαταρια", "Τρυπες - Topic", null, 180)
        assertEquals("https://music.youtube.com/watch?v=abcdefghijk", resolvedAkouTrackUrl(entries[0], listOf(wrongArtist, matching)))
        assertNull(resolvedAkouTrackUrl(entries[0], listOf(wrongArtist)))
    }

    @Test fun noMatchIsEmpty() {
        assertEquals(emptyList<RecognizedSong>(), filterAkouHistory(entries, "zzzz"))
    }
}
