package de.mm20.launcher2.ui.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoteEditPolicyTest {
    @Test fun closingAnUntouchedEditorDoesNotWriteItsStaleSnapshot() {
        val opened = Note(title = "Old", modifiedAt = 1L)
        assertNull(noteToSaveOnClose(opened, changed = false))
        val edited = opened.copy(title = "Local edit")
        assertEquals(edited, noteToSaveOnClose(edited, changed = true))
    }

    @Test fun undoChangesTheArchiveFlagWithoutRevertingAConcurrentEdit() {
        val updated = Note(title = "New synced title", body = "New text", archived = true, remoteId = "remote", modifiedAt = 2L)
        assertEquals(updated.copy(archived = false), archiveChange(updated, expectedArchived = true, archived = false))
    }

    @Test fun staleArchiveActionsDoNotModifyTrashedNotesOrAnUnexpectedArchiveState() {
        assertNull(archiveChange(Note(archived = true, trashed = true), expectedArchived = true, archived = false))
        assertNull(archiveChange(Note(archived = false), expectedArchived = true, archived = false))
    }
}
