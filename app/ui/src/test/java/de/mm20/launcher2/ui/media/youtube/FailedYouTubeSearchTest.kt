package de.mm20.launcher2.ui.media.youtube

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailedYouTubeSearchTest {
    @Test fun retryIsBoundToTheOriginalQueryAndSource() {
        val failed = FailedYouTubeSearch("jazz", true)
        assertTrue(failed.matches(" jazz ", true))
        assertFalse(failed.matches("jazz", false))
        assertFalse(failed.matches("rock", true))
        assertFalse(failed.matches("", true))
    }
}
