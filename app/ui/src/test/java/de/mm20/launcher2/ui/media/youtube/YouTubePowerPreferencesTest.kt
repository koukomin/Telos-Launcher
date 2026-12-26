package de.mm20.launcher2.ui.media.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubePowerPreferencesTest {

    @Test
    fun isShortVideo_detectsShortsByUrlTagOrDuration() {
        assertTrue(YouTubePowerPreferences.isShortVideo("https://youtube.com/shorts/abc123", "Clip", 120L))
        assertTrue(YouTubePowerPreferences.isShortVideo("https://youtube.com/watch?v=1", "Funny #Shorts", 120L))
        assertTrue(YouTubePowerPreferences.isShortVideo("https://youtube.com/watch?v=1", "Quick tip", 45L))
        assertFalse(YouTubePowerPreferences.isShortVideo("https://youtube.com/watch?v=1", "Full Documentary", 1800L))
    }

    @Test
    fun normalizeTitle_cleansAllCapsClickbait() {
        assertEquals(
            "You won't believe what happened next!!",
            YouTubePowerPreferences.normalizeTitle("YOU WON'T BELIEVE WHAT HAPPENED NEXT!!"),
        )
        assertEquals(
            "Normal Mixed Case Title",
            YouTubePowerPreferences.normalizeTitle("Normal Mixed Case Title"),
        )
    }
}
