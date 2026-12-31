package de.mm20.launcher2.services.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraVideoSpeedTest {
    @Test fun shortTimelapseKeepsEnoughFramesForAPlayableClip() {
        val mode = CameraVideoMode.Timelapse
        assertEquals(1f, mode.speedForClip(100_000_000, 30), 0f)
        assertEquals(5f, mode.speedForClip(1_000_000_000, 30), 0f)
        assertEquals(30f, mode.speedForClip(30_000_000_000, 30), 0f)
    }

    @Test fun hyperlapseHasItsOwnSpeedAndStandardVideoIsUnaffected() {
        assertEquals(5f, CameraVideoMode.Hyperlapse.speedForClip(3_000_000_000, 30), 0f)
        assertEquals(1f, CameraVideoMode.Standard.speedForClip(3_000_000_000, 30), 0f)
    }
}
