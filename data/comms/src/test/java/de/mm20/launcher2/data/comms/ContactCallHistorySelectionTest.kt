package de.mm20.launcher2.data.comms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ContactCallHistorySelectionTest {
    @Test
    fun `greek international and national forms match conservatively`() {
        assertEquals(ContactHistoryMatch.Exact, contactHistoryMatch(listOf("0030 210 123 4567"), "2101234567") { _, _ -> false })
    }

    @Test
    fun `suffix and loose-only matches stop deletion`() {
        assertEquals(ContactHistoryMatch.Ambiguous, contactHistoryMatch(listOf("+1 202 555 0123"), "2025550123") { _, _ -> false })
        assertEquals(ContactHistoryMatch.Ambiguous, contactHistoryMatch(listOf("111234567"), "999234567") { _, _ -> true })
        assertEquals(ContactHistoryMatch.None, contactHistoryMatch(listOf("111234567"), "999234567") { _, _ -> false })
    }

    @Test
    fun `empty matches never create an unrestricted deletion`() {
        assertNull(contactCallHistorySelection(emptyList()))
    }

    @Test
    fun `a large history includes every distinct matched id`() {
        val selection = contactCallHistorySelection((1L..6000L).toList() + 6000L)!!
        assertTrue(selection.startsWith("_id IN (1,2,3,"))
        assertTrue(selection.endsWith(",5999,6000)"))
        assertEquals(6000, selection.removePrefix("_id IN (").removeSuffix(")").split(',').size)
    }

    @Test
    fun `invalid provider ids fail before deletion`() {
        try {
            contactCallHistorySelection(listOf(1, -1))
            fail("Invalid IDs must fail")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
