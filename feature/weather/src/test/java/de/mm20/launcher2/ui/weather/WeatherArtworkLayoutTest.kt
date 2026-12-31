package de.mm20.launcher2.ui.weather

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherArtworkLayoutTest {
    @Test fun artworkLeavesRoomForLargeTextInShortWindows() {
        assertEquals(108f, weatherArtworkMaxHeight(360f, 2f), 0.01f)
        assertEquals(192f, weatherArtworkMaxHeight(640f, 2f), 0.01f)
        assertEquals(280f, weatherArtworkMaxHeight(1200f, 1f), 0.01f)
    }
}
