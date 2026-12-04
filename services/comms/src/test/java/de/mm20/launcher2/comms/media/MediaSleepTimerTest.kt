package de.mm20.launcher2.comms.media

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaSleepTimerTest {
    @Test
    fun countdownIsClampedAtExpiry() {
        val timer = MediaSleepDeadline(910_000, 900_000)
        assertEquals(900_000L, timer.remaining(10_000))
        assertEquals(20_000L, timer.remaining(890_000))
        assertEquals(0L, timer.remaining(910_001))
    }

    @Test
    fun extendAddsTenMinutesToTheActiveDeadline() {
        val timer = MediaSleepDeadline(910_000, 900_000).extend(600_000)
        assertEquals(620_000L, timer.remaining(890_000))
        assertEquals(1_500_000L, timer.durationMs)
    }

    @Test
    fun fadeRestoresVolumeAndRespectsChangesDuringFade() {
        val fade = MediaSleepFade(.8f)
        assertEquals(.4f, fade.next(10_000, .8f), .00001f)
        assertEquals(.2f, fade.next(5_000, .4f), .00001f)
        assertEquals(.8f, fade.restore(.2f), .00001f)
        assertEquals(.1f, fade.next(5_000, .4f), .00001f)
        assertEquals(.4f, fade.restore(.1f), .00001f)
    }
}
