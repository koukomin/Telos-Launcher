package de.mm20.launcher2.ui.notes

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesIdValidationTest {
    @Test fun idsThatBecomeFileNamesAreValidated() {
        assertTrue(NotesStore.isValidId("550e8400-e29b-41d4-a716-446655440000"))
        assertFalse(NotesStore.isValidId("../outside"))
        assertFalse(NotesStore.isValidId("a/b"))
        assertFalse(NotesStore.isValidId(".."))
        assertFalse(NotesStore.isValidId(""))
        assertFalse(NotesStore.isValidId("a".repeat(129)))
    }
}
