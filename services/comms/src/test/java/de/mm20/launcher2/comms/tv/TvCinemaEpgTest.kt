package de.mm20.launcher2.comms.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvCinemaEpgTest {
    @Test fun upcomingStartsWithCurrentAndRespectsLimit() {
        val programmes = TvChannelProgrammes.of(
            listOf(
                TvProgramme(0, 100, "Past"),
                TvProgramme(100, 200, "Now"),
                TvProgramme(200, 300, "Next"),
                TvProgramme(300, 400, "Later"),
            )
        )
        assertEquals(listOf("Now", "Next"), programmes.upcoming(now = 150, limit = 2).map { it.title })
        assertTrue(programmes.upcoming(now = 500).isEmpty())
    }
}
