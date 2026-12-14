package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class LyricsCacheKeyTest {
    @Test fun ordinaryMetadataKeepsItsExistingOfflineCacheKey() {
        val oldKey = MessageDigest.getInstance("MD5").digest("Artist|Song|Album|180".toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals(oldKey, LyricsCacheKey.forRecording("Artist", "Song", "Album", 180_900))
    }

    @Test fun separatorCharactersCannotMixDifferentRecordings() {
        val first = LyricsCacheKey.forRecording("A|B", "C", "Album", 180_000)
        val second = LyricsCacheKey.forRecording("A", "B|C", "Album", 180_000)
        assertTrue(first.startsWith("v2-"))
        assertTrue(second.startsWith("v2-"))
        assertNotEquals(first, second)
    }

    @Test fun albumAndDurationArePartOfTheKey() {
        val first = LyricsCacheKey.forRecording("Artist", "Song", "Studio", 180_000)
        assertNotEquals(first, LyricsCacheKey.forRecording("Artist", "Song", "Live", 180_000))
        assertNotEquals(first, LyricsCacheKey.forRecording("Artist", "Song", "Studio", 200_000))
    }
}
