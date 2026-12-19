package de.mm20.launcher2.comms.media

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicQueueSnapshotTest {
    @Test fun keepsCurrentSongAcrossTheQueueLimit() {
        for (current in listOf(0, 999, 1000, 1999, 2499)) {
            val saved = mutableListOf<Int>()
            val index = saveMusicQueue(2500, current, saved::add)
            assertEquals(1000, saved.size)
            assertEquals(current, saved[index])
            assertEquals(saved.sorted(), saved)
        }
    }

    @Test fun skippedItemsCannotTransferThePositionToAnotherSong() {
        assertEquals(1, saveMusicQueue(4, 2) { it != 0 })
        assertEquals(-1, saveMusicQueue(4, 2) { it != 2 })
        assertEquals(-1, saveMusicQueue(4, -1) { true })
    }
}
