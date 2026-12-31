package de.mm20.launcher2.ui.comms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CommsPresentationTest {
    @Test fun highlightsAccentsAndMultipleTermsAtOriginalOffsets() {
        val text = "Καλημέρα, φίλε! Καλημέρα"
        assertEquals(listOf(0..7, 16..23, 10..13), searchHighlightRanges(text, "ΚΑΛΗΜΕΡΑ φιλε"))
    }

    @Test fun highlightsGreeklishMatchesAsWholeWords() {
        assertEquals(listOf(0..6), searchHighlightRanges("Γιάννης Παπαδόπουλος", "giannis"))
        assertTrue(searchHighlightRanges("Γιάννης", "zzz").isEmpty())
    }

    @Test fun handlesSupplementaryCharactersAndEmptyQueries() {
        assertEquals(listOf(3..6), searchHighlightRanges("😀 test", "TEST"))
        assertTrue(searchHighlightRanges("abc", "  ").isEmpty())
    }

    @Test fun groupsDaysUsingLocalTimeAcrossDaylightSavings() {
        val zone = TimeZone.getTimeZone("Europe/Athens")
        fun time(day: Int, hour: Int) = Calendar.getInstance(zone).apply {
            clear(); set(2026, Calendar.MARCH, day, hour, 0)
        }.timeInMillis
        assertTrue(sameHistoryDay(time(29, 0), time(29, 23), zone))
        assertFalse(sameHistoryDay(time(29, 23), time(30, 0), zone))
    }
}
