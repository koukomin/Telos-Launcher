package de.mm20.launcher2.ui.media.hub

import org.junit.Assert.assertEquals
import org.junit.Test

class HubMiniPlayerProgressTest {

    @Test fun fraction_unknownDurationIsZero() {
        assertEquals(0f, hubProgressFraction(5_000L, 0L), 0.001f)
        assertEquals(0f, hubProgressFraction(5_000L, -1L), 0.001f)
    }

    @Test fun fraction_clampedToTrack() {
        assertEquals(0f, hubProgressFraction(-1_000L, 10_000L), 0.001f)
        assertEquals(0.25f, hubProgressFraction(2_500L, 10_000L), 0.001f)
        assertEquals(1f, hubProgressFraction(99_000L, 10_000L), 0.001f)
    }
}
