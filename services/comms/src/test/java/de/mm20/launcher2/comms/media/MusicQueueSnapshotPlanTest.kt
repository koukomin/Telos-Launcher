package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Test

class MusicQueueSnapshotPlanTest {
    @Test fun currentTrackBeyondLegacyLimitIsSavedAfterTheOriginalPrefix() {
        val plan = MusicQueueSnapshotPlan.select(2_000, 1_500, 1_000) { "track-$it" }!!
        assertEquals(1_001, plan.items.size)
        assertEquals((0 until 1_000).map { "track-$it" }, plan.items.take(1_000))
        assertEquals(1_000, plan.currentIndex)
        assertEquals("track-1500", plan.items[plan.currentIndex])
    }

    @Test fun skippedEntriesDoNotShiftTheRestoredTrack() {
        val plan = MusicQueueSnapshotPlan.select(10, 5, 10) { index ->
            if (index == 0 || index == 3) null else "track-$index"
        }!!
        assertEquals(3, plan.currentIndex)
        assertEquals("track-5", plan.items[plan.currentIndex])
    }

    @Test fun missingCurrentTrackIsNeverMappedToAnotherItem() {
        assertNull(MusicQueueSnapshotPlan.select(10, 5, 10) { index -> if (index == 5) null else index })
        assertNull(MusicQueueSnapshotPlan.select(2_000, 1_500, 1_000) { index -> if (index == 1_500) null else index })
        assertNull(MusicQueueSnapshotPlan.select(10, -1, 10) { it })
        assertNull(MusicQueueSnapshotPlan.select(0, 0, 10) { it })
    }
}
