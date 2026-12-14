package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Test

class MusicQueueStopPolicyTest {
    @Test fun onlyStopsAfterTheLatestSnapshotIfPlaybackIsStillIdle() {
        assertTrue(MusicQueueStopPolicy.mayStop(3, 3, false, false, false, true))
        assertFalse(MusicQueueStopPolicy.mayStop(3, 4, false, false, false, true))
        assertFalse(MusicQueueStopPolicy.mayStop(3, 3, true, false, false, true))
        assertFalse(MusicQueueStopPolicy.mayStop(3, 3, false, true, false, true))
        assertFalse(MusicQueueStopPolicy.mayStop(3, 3, false, false, true, true))
        assertFalse(MusicQueueStopPolicy.mayStop(3, 3, false, false, false, false))
    }
}
