package de.mm20.launcher2.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class KeyboardCandidateLayoutTest {
    @Test
    fun greekPrefixUsesTopCompletionInCentreWithAlternatives() {
        val visible = visibleKeyboardCandidates(
            listOf("καλημέρα", "καλησπέρα", "καληνύχτα", "καλή συνέχεια"),
            "καλ",
        )
        assertEquals(listOf("καλησπέρα", "καλημέρα", "καληνύχτα"), visible.map { it?.word })
        assertTrue(visible[1]!!.isTop)
        assertFalse(visible[1]!!.isVerbatim)
    }

    @Test
    fun visibleSignatureChangesOnlyWhenDisplayedCandidateChanges() {
        val before = visibleKeyboardCandidates(listOf("hello", "help", "helm", "held"), "hel")
        assertEquals(before, visibleKeyboardCandidates(listOf("hello", "help", "helm", "helper"), "hel"))
        assertNotEquals(before, visibleKeyboardCandidates(listOf("hello", "help", "helicopter", "held"), "hel"))
        assertTrue(visibleKeyboardCandidates(emptyList(), "secret").isEmpty())
    }

    @Test
    fun correctionKeepsVerbatimAndSingleCompletionStaysCentred() {
        val correction = visibleKeyboardCandidates(listOf("hello", "help", "helm"), "helo")
        assertEquals("helo", correction[0]?.word)
        assertTrue(correction[0]!!.isVerbatim)
        assertEquals("hello", correction[1]?.word)
        assertTrue(correction[1]!!.isTop)
        val single = visibleKeyboardCandidates(listOf("καλημέρα"), "καλ")
        assertNull(single[0])
        assertEquals("καλημέρα", single[1]?.word)
        assertNull(single[2])
    }
}
