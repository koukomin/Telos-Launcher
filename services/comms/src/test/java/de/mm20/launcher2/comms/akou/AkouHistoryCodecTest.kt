package de.mm20.launcher2.comms.akou

import org.junit.Assert.*
import org.junit.Test

class AkouHistoryCodecTest {
    private fun song(at: Long, pinned: Boolean = false) =
        RecognizedSong("Song $at", "Artist", "Album", at, pinned = pinned)

    @Test fun legacyHistoryMigratesWithoutLosingMetadata() {
        val old = """[{"title":"Μπαταρία","artist":"Τρύπες","album":"Κεφάλι γεμάτο χρυσάφι","at":1,"year":"1996"}]"""
        val entry = decodeAkouHistory(old).single()
        assertEquals("Μπαταρία", entry.title)
        assertEquals("Τρύπες", entry.artist)
        assertEquals("Κεφάλι γεμάτο χρυσάφι", entry.album)
        assertEquals("1996", entry.year)
        assertFalse(entry.pinned)
        assertNull(entry.resolvedUrl)
        val edited = entry.copy(pinned = true, resolvedUrl = "https://youtu.be/abcdefghijk?feature=share")
        val restored = decodeAkouHistory(encodeAkouHistory(listOf(edited))).single()
        assertTrue(restored.pinned)
        assertEquals("https://music.youtube.com/watch?v=abcdefghijk", restored.resolvedUrl)
    }

    @Test fun pinsSurviveNormalHistoryLimitAndSortFirst() {
        val pinned = song(0, pinned = true)
        val recent = (1L..105L).map { song(it) }
        val visible = retainAkouHistory(recent + pinned)
        assertEquals(101, visible.size)
        assertEquals(pinned, visible.first())
        assertEquals(105L, visible[1].recognizedAt)
        assertEquals(visible, decodeAkouHistory(encodeAkouHistory(visible)))
    }

    @Test fun undoRestoresMetadataAcrossSerializationAndDoesNotDuplicate() {
        val deleted = song(20, pinned = true).copy(coverUrl = "https://example.com/art", year = "2024",
            resolvedUrl = "https://music.youtube.com/watch?v=abcdefghijk")
        var persisted = encodeAkouHistory(listOf(song(30), deleted))
        val remaining = decodeAkouHistory(persisted).filterNot { it.sameAs(deleted) }
        persisted = encodeAkouHistory(remaining)
        assertEquals(listOf(song(30)), decodeAkouHistory(persisted))
        val restored = restoreAkouEntry(decodeAkouHistory(persisted), deleted)
        persisted = encodeAkouHistory(restored)
        assertEquals(listOf(deleted, song(30)), decodeAkouHistory(persisted))
        assertEquals(restored, restoreAkouEntry(restored, deleted))
    }

    @Test fun undoReservesSpaceIfRecognitionFilledTheHistory() {
        val full = (2L..101L).map { song(it) }
        val restored = restoreAkouEntry(full, song(1))
        assertEquals(100, restored.size)
        assertTrue(restored.any { it.recognizedAt == 1L })
        assertTrue(restored.any { it.recognizedAt == 101L })
    }

    @Test fun malformedAndNonWatchLinksAreNotPersisted() {
        assertNull(canonicalAkouTrackUrl("https://example.com/watch?v=abcdefghijk"))
        assertNull(canonicalAkouTrackUrl("https://music.youtube.com/search?q=artist"))
        val unsafe = song(1).copy(resolvedUrl = "file:///private/data")
        assertNull(decodeAkouHistory(encodeAkouHistory(listOf(unsafe))).single().resolvedUrl)
        assertEquals(listOf(song(2)), decodeAkouHistory("""[{},{"title":"Song 2","artist":"Artist","album":"Album","at":2}]"""))
    }

    @Test fun encodedKeysDoNotCollideWhenTitlesAndArtistsContainColons() {
        val a = song(1).copy(title = "a:b", artist = "c")
        val b = song(1).copy(title = "a", artist = "b:c")
        assertNotEquals(a.historyKey(), b.historyKey())
        assertEquals(2, retainAkouHistory(listOf(a, b)).size)
    }
}
