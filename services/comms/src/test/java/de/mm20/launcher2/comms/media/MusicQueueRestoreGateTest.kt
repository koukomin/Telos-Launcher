package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Test

class MusicQueueRestoreGateTest {
    @Test fun emptyStartupCannotClearTheSavedQueue() {
        val gate = MusicQueueRestoreGate()
        assertFalse(gate.maySave(0))
        assertTrue(gate.mayRestore(0))
        assertTrue(gate.maySave(0))
    }

    @Test fun aNewQueueWinsEvenIfItIsClearedBeforeTheDiskReadReturns() {
        val gate = MusicQueueRestoreGate()
        gate.onTimeline(4)
        assertFalse(gate.mayRestore(0))
        assertTrue(gate.maySave(0))
    }

    @Test fun aQueueAlreadySelectedCannotBeReplaced() {
        val gate = MusicQueueRestoreGate()
        assertFalse(gate.mayRestore(3))
        assertTrue(gate.maySave(3))
    }
}
