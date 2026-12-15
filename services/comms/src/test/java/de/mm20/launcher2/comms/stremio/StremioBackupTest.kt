package de.mm20.launcher2.comms.stremio

import org.junit.Assert.*
import org.junit.Test

class StremioBackupTest {
    @Test fun localProfilesAreNotShownAsSignedInAccounts() {
        assertFalse(StremioBackup.isSignedIn(null, "anonymous"))
        assertFalse(StremioBackup.isSignedIn("profile:kids", "legacy"))
        assertTrue(StremioBackup.isSignedIn("person@example.org", "legacy"))
    }

    @Test fun roundTripKeepsProgressButNeverExportsStreamOrPosterUrls() {
        val library = listOf(LibraryEntry("series", "tt123", "Series", "https://example.org/poster?token=secret", 100))
        val watching = listOf(WatchProgress("series", "tt123", "Series", "https://example.org/poster?token=secret",
            "tt123:1:2", "Episode", 200, "https://example.org/stream?token=secret", 30, 100, 40,
            false, listOf("tt123:1:1", "tt123:1:2"), 30.0, "tt123:1:2"))
        val bytes = StremioBackup.encode(library, watching)
        assertFalse(bytes.toString(Charsets.UTF_8).contains("secret"))
        val decoded = StremioBackup.decode(bytes)
        assertEquals(library.single().copy(poster = null), decoded.library.single())
        assertEquals(watching.single().copy(poster = null, stream = null), decoded.watching.single())
    }

    @Test fun rejectsUnknownFormatsUnsafeIdsAndOversizeInputs() {
        assertThrows(Exception::class.java) { StremioBackup.decode("{}".toByteArray()) }
        assertThrows(Exception::class.java) { StremioBackup.decode(ByteArray(StremioBackup.MAX_BYTES + 1)) }
        assertThrows(Exception::class.java) {
            StremioBackup.encode(listOf(LibraryEntry("movie", "https://host/?token=secret", "Movie", null, 1)), emptyList())
        }
    }

    @Test fun rejectsDuplicateOrInvalidRecordsInsteadOfPartiallyRestoring() {
        val entry = LibraryEntry("movie", "tt456", "Movie", null, 1)
        val bytes = StremioBackup.encode(listOf(entry, entry), emptyList())
        assertThrows(Exception::class.java) { StremioBackup.decode(bytes) }
        val invalid = bytes.toString(Charsets.UTF_8).replace("\"at\":1", "\"at\":-1")
        assertThrows(Exception::class.java) { StremioBackup.decode(invalid.toByteArray()) }
    }
}
