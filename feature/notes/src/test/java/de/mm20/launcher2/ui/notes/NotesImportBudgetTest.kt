package de.mm20.launcher2.ui.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesImportBudgetTest {

    @Test
    fun aggregateBytesAreCappedAcrossEntries() {
        val budget = NotesImport.ImportBudget(maxBytes = 100, maxNotes = 10)
        assertTrue(budget.tryConsume(60))
        assertTrue(budget.tryConsume(40))
        assertFalse(budget.tryConsume(1))
        assertTrue(budget.exhausted)
    }

    @Test
    fun oversizedEntryDoesNotConsumeBudget() {
        val budget = NotesImport.ImportBudget(maxBytes = 100, maxNotes = 10)
        assertFalse(budget.tryConsume(101))
        assertEquals(100L, budget.remainingBytes)
        assertTrue(budget.tryConsume(100))
    }

    @Test
    fun noteCountIsCapped() {
        val budget = NotesImport.ImportBudget(maxBytes = 1000, maxNotes = 2)
        val notes = listOf(Note(title = "a"), Note(title = "b"), Note(title = "c"))
        assertEquals(listOf("a", "b"), budget.takeNotes(notes).map { it.title })
        assertTrue(budget.exhausted)
        assertEquals(emptyList<Note>(), budget.takeNotes(notes))
    }
}
