package de.mm20.launcher2.comms.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicQueueWindowTest {
    @Test fun keepsThePlayingTrackAcrossTheSaveLimit() {
        for (current in listOf(0, 999, 1000, 2500, 4999)) {
            val saved = mutableListOf<Int>()
            val index = saveMusicWindow(5000, current, saved::add)
            assertEquals(1000, saved.size)
            assertEquals(current, saved[checkNotNull(index)])
        }
    }

    @Test fun skippedItemsDoNotShiftPlaybackToAnotherSong() {
        assertEquals(1, saveMusicWindow(4, 2) { it != 0 })
        assertNull(saveMusicWindow(4, 2) { it != 2 })
    }
}
