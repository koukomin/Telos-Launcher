package de.mm20.launcher2.ui.media.music

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicQueueOrderTest {
    @Test fun followsThePlayersShuffledOrderUsingOriginalIndices() {
        val next = mapOf(2 to 0, 0 to 3, 3 to 1, 1 to -1)
        assertEquals(listOf(3, 1), MusicQueueOrder.after(0, 4) { next[it] ?: -1 })
        assertEquals(listOf(0, 3, 1), MusicQueueOrder.after(2, 4) { next[it] ?: -1 })
    }

    @Test fun repeatAllWrapsOnceWithoutRepeatingTheCurrentTrack() {
        val next = mapOf(2 to 0, 0 to 3, 3 to 1, 1 to 2)
        assertEquals(listOf(3, 1, 2), MusicQueueOrder.after(0, 4) { next[it] ?: -1 })
        assertEquals(emptyList<Int>(), MusicQueueOrder.after(0, 1) { 0 })
    }

    @Test fun ordinaryOrderAndInvalidPlayerStateAreSafe() {
        assertEquals(listOf(2, 3), MusicQueueOrder.after(1, 4) { it + 1 })
        assertEquals(emptyList<Int>(), MusicQueueOrder.after(-1, 4) { it + 1 })
        assertEquals(emptyList<Int>(), MusicQueueOrder.after(0, 0) { it + 1 })
        assertEquals(emptyList<Int>(), MusicQueueOrder.after(0, 4, 0) { it + 1 })
    }

    @Test fun longQueuesStayBounded() {
        assertEquals((1..100).toList(), MusicQueueOrder.after(0, 500) { it + 1 })
    }
}
