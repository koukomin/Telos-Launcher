package de.mm20.launcher2.ui.media.photos

import org.junit.Assert.*
import org.junit.Test

class SlideshowOrderTest {
    @Test fun visitsEntireAlbumBeforeRepeating() {
        val pages = (0..600).toList()
        val order = SlideshowOrder()
        var current = 200
        val seen = mutableSetOf(current)
        repeat(600) {
            current = order.next(pages, current)
            assertTrue(seen.add(current))
        }
        assertEquals(pages.toSet(), seen)
        assertNotEquals(current, order.next(pages, current))
    }
}
