package de.mm20.launcher2.ui.fit

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class FitHealthDayTest {
    @Test
    fun localDayInGreeceStartsBeforeUtcMidnight() {
        assertEquals(
            Instant.parse("2026-12-13T22:00:00Z"),
            fitLocalDayStart(Instant.parse("2026-12-14T00:30:00Z"), ZoneId.of("Europe/Athens")),
        )
    }

    @Test
    fun localDayWestOfUtcStartsAfterUtcMidnight() {
        assertEquals(
            Instant.parse("2026-12-13T08:00:00Z"),
            fitLocalDayStart(Instant.parse("2026-12-14T00:30:00Z"), ZoneId.of("America/Los_Angeles")),
        )
    }

    @Test
    fun startOfDayUsesTheOffsetAtMidnightAcrossDaylightSaving() {
        assertEquals(
            Instant.parse("2026-03-28T22:00:00Z"),
            fitLocalDayStart(Instant.parse("2026-03-29T18:00:00Z"), ZoneId.of("Europe/Athens")),
        )
    }
}
