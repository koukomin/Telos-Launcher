package de.mm20.launcher2.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardPowerToolsTest {

    @Test
    fun accentPopupsFor_supportsGreekAndLatinDiacritics() {
        assertEquals(listOf("ί", "ϊ", "ΐ"), KeyboardPowerTools.accentPopupsFor('ι'))
        assertTrue("ά" in KeyboardPowerTools.accentPopupsFor('α'))
        assertTrue("Ä" in KeyboardPowerTools.accentPopupsFor('A'))
        assertTrue("ñ" in KeyboardPowerTools.accentPopupsFor('n'))
    }

    @Test
    fun greeklishToGreek_convertsDigraphsAndFinalSigma() {
        assertEquals("καλιμερα", KeyboardPowerTools.greeklishToGreek("kalimera"))
        assertEquals("θεσσαλονικι", KeyboardPowerTools.greeklishToGreek("thessaloniki"))
        assertEquals("ψαρι", KeyboardPowerTools.greeklishToGreek("psari"))
        assertEquals("νικος", KeyboardPowerTools.greeklishToGreek("nikos"))
    }

    @Test
    fun pruneExpiredClipboard_keepsPinnedAndDropsExpiredSensitive() {
        val now = 2_000_000L
        val items = listOf(
            ClipboardSnippet("1", "123456", pinned = false, sensitive = true, createdAtMs = now - KeyboardPowerTools.SENSITIVE_EXPIRY_MS - 1000L),
            ClipboardSnippet("2", "my@email.com", pinned = true, sensitive = true, createdAtMs = now - KeyboardPowerTools.SENSITIVE_EXPIRY_MS - 1000L),
            ClipboardSnippet("3", "hello", pinned = false, sensitive = false, createdAtMs = now - KeyboardPowerTools.SENSITIVE_EXPIRY_MS - 1000L),
        )
        val kept = KeyboardPowerTools.pruneExpiredClipboard(items, now)
        assertEquals(listOf("2", "3"), kept.map { it.id })
    }
}
