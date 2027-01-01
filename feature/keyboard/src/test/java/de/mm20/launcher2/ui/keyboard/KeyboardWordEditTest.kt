package de.mm20.launcher2.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class KeyboardWordEditTest {
    @Test
    fun suggestionReplacesThePrefixAndUndoRestoresItAcrossScripts() {
        for ((prefix, word) in listOf("καλ" to "καλημέρα", "mer" to "merci", "رس" to "رسالة", "नम" to "नमस्ते")) {
            val edit = KeyboardWordEdit.suggestion(prefix, word)!!
            assertTrue(edit.matches(prefix, hasSelection = false))
            assertFalse(edit.matches("x", hasSelection = false))
            assertFalse(edit.matches(prefix, hasSelection = true))
            assertFalse(edit.matches(null, hasSelection = false))
            assertEquals("$word ", edit.after)
            assertTrue(edit.reverse().matches("$word ", hasSelection = false))
            assertEquals(prefix, edit.reverse().after)
        }
    }

    @Test
    fun backwardWordDeletionHandlesWhitespaceCombiningMarksAndSurrogates() {
        assertEquals(6, keyboardPreviousWordLength("hello world "))
        assertEquals(3, keyboardPreviousWordLength("one  δύο"))
        assertEquals(2, keyboardPreviousWordLength("hi 😀"))
        assertEquals(2, keyboardPreviousWordLength("x e\u0301"))
        assertEquals(0, keyboardPreviousWordLength(""))
    }

    @Test
    fun blankPrefixCannotReplaceAnEditorSelection() {
        assertNull(KeyboardWordEdit.suggestion("", "word"))
    }
}
