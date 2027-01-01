package de.mm20.launcher2.ui.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
    private fun archive(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun oversizedMemberRejectsWholeArchiveBeforeNextEntry() {
        val zip = archive("large.md" to "x".repeat(200_000), "later.md" to "later")
        val budget = NotesImport.ImportBudget(maxBytes = 32, maxNotes = 10)
        assertThrows(NotesImport.ImportLimitExceeded::class.java) {
            NotesImport.readArchive(ByteArrayInputStream(zip), budget)
        }
        assertEquals(32L, budget.remainingBytes)
    }

    @Test
    fun emptyEntriesAlsoConsumeEntryBudget() {
        val zip = archive("a/" to "", "b/" to "", "c/" to "")
        assertThrows(NotesImport.ImportLimitExceeded::class.java) {
            NotesImport.readArchive(ByteArrayInputStream(zip), NotesImport.ImportBudget(maxEntries = 2))
        }
    }

    @Test
    fun enexParserStopsBeforeConstructingExcessNotes() {
        val enex = "<note><title>A</title></note>".repeat(3)
        assertThrows(NotesImport.ImportLimitExceeded::class.java) {
            NotesImport.readFile("notes.enex", enex, maxNotes = 2)
        }
    }
    @Test
    fun traversalMemberCannotBecomeAFileNameOrTitle() {
        val zip = archive("../../private.md" to "bad")
        assertThrows(IllegalArgumentException::class.java) {
            NotesImport.readArchive(ByteArrayInputStream(zip), NotesImport.ImportBudget())
        }
    }
}
