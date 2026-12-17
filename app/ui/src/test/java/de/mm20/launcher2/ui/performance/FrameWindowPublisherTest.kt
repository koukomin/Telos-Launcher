package de.mm20.launcher2.ui.performance

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameWindowPublisherTest {
    @Test fun completedWindowSurvivesScrollStopButNotReset() {
        val pending = mutableListOf<() -> Unit>()
        val delivered = mutableListOf<ScrollFramePolicy.Window>()
        val publisher = FrameWindowPublisher({ pending.add(it) }, { delivered.add(it) })
        val first = ScrollFramePolicy.Window(60, 10, 15, false)
        val oldEpoch = publisher.epoch()
        publisher.schedule(oldEpoch, first)
        // Stopping a scroll does not invalidate the epoch.
        pending.removeAt(0).invoke()
        assertEquals(listOf(first), delivered)
        publisher.schedule(oldEpoch, first)
        publisher.invalidate()
        pending.removeAt(0).invoke()
        assertEquals(listOf(first), delivered)
        val current = ScrollFramePolicy.Window(60, 2, 10, true)
        publisher.schedule(publisher.epoch(), current)
        pending.removeAt(0).invoke()
        assertEquals(listOf(first, current), delivered)
    }
}
