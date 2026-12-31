package de.mm20.launcher2.ui.media.docs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TelosViewPreferencesTest {

    @Test
    fun pdfReadingTheme_cyclesAndProducesColorFilters() {
        assertEquals(PdfReadingTheme.Sepia, PdfReadingTheme.Light.next())
        assertEquals(PdfReadingTheme.NightInvert, PdfReadingTheme.Sepia.next())
        assertEquals(PdfReadingTheme.Light, PdfReadingTheme.NightInvert.next())
        assertNull(PdfReadingTheme.Light.toColorFilter())
        assertNotNull(PdfReadingTheme.Sepia.toColorFilter())
        assertNotNull(PdfReadingTheme.NightInvert.toColorFilter())
    }

    @Test
    fun readingProgress_roundTripsJsonCleanly() {
        val list = listOf(
            ReadingProgress("content://doc/1", "Manual.pdf", 13, 82, 123456L),
            ReadingProgress("content://doc/2", "Manga.cbz", 0, 24, 123457L),
        )
        val json = TelosViewPreferences.serializeProgressJson(list)
        val parsed = TelosViewPreferences.parseProgressJson(json)
        assertEquals(list, parsed)
        assertEquals(14f / 82f, parsed[0].fraction, 0.001f)
    }
}
