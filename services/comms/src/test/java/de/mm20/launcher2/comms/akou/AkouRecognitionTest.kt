package de.mm20.launcher2.comms.akou

import org.junit.Assert.*
import org.junit.Test

class AkouRecognitionTest {
    @Test fun actualProviderResultUsesReturnedMetadata() {
        val song = AkouRecognition.parseResponse("""{"matches":[{"id":"1"}],"track":{"title":"Song","subtitle":"Artist","images":{"coverarthq":"https://img/cover.jpg"},"sections":[{"metadata":[{"title":"Album","text":"Album"},{"title":"Released","text":"1974"}]}]}}""")!!
        assertEquals("Song", song.title)
        assertEquals("Artist", song.artist)
        assertEquals("Album", song.album)
        assertEquals("1974", song.year)
        assertEquals("https://img/cover.jpg", song.coverUrl)
        assertTrue(song.recognizedAt > 0)
    }
    @Test fun noMatchRemainsNoMatch() {
        assertNull(AkouRecognition.parseResponse("""{"matches":[]}"""))
    }
    @Test fun providerFailureNeverBecomesASong() {
        assertThrows(IllegalStateException::class.java) { AkouRecognition.parseResponse("""{"error":"rate limited"}""") }
    }
    @Test fun invalidMetadataNeverBecomesASong() {
        assertThrows(IllegalStateException::class.java) {
            AkouRecognition.parseResponse("""{"matches":[{}],"track":{"title":"  "}}""")
        }
    }
}
