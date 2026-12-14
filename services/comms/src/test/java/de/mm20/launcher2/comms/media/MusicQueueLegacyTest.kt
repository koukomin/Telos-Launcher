package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Test

class MusicQueueLegacyTest {
    @Test fun migratesAnOlderSnapshotWithoutShiftingItsCurrentTrack() {
        val raw = """[{"id":"0","uri":"content://audio/0"},{"id":"missing"},{"id":"2","uri":"content://audio/2"}]"""
        val migrated = MusicQueueLegacy.read(raw, 0, 2, 123, true, 2)!!
        assertEquals(listOf("0", "2"), migrated.tracks.map { it.id })
        assertEquals(1, migrated.currentIndex)
        assertEquals(123L, migrated.position)
        assertNull(MusicQueueLegacy.read(raw, 0, 1, 123, false, 0))
        assertNull(MusicQueueLegacy.read(raw, 0, 9, 123, false, 0))
    }

    @Test fun newerLegacyFallbackOrClearWinsOverAnOlderFullFile() {
        val track = MusicQueueTrack("1", "content://audio/1", "", "", "", "")
        val oldFull = MusicQueueState(3, listOf(track), 0, 1, false, 0)
        val clear = MusicQueueLegacy.read(null, 4, 0, 0, false, 0)!!
        assertEquals(clear, MusicQueueLegacy.newest(oldFull, clear, 4))
        assertNull(MusicQueueLegacy.newest(oldFull, null, 4))
        val newFull = oldFull.copy(version = 4, position = 20)
        assertEquals(newFull, MusicQueueLegacy.newest(newFull, clear, 4))
        assertEquals(newFull, MusicQueueLegacy.newest(newFull, clear, 3))
    }
}
