package de.mm20.launcher2.ui.media.music

import de.mm20.launcher2.comms.media.TagEditor
import org.junit.Assert.*
import org.junit.Test

class MusicTagWriteSessionTest {
    @Test fun permissionResultKeepsTheOriginalSongAndTags() {
        val session = MusicTagWriteSession()
        val edit = MusicTagWrite.Tags("content://music/first", TagEditor.Tags(title = "Original song"))
        session.beginPermission(edit)
        // Another track can become current while Android's permission dialog is visible.
        assertEquals(edit, session.finishPermission(true))
        assertNull(session.finishPermission(true))
    }

    @Test fun coverPickerAndPermissionKeepTheOriginalSong() {
        val session = MusicTagWriteSession()
        session.beginCoverPick("content://music/first")
        val edit = session.finishCoverPick("content://pictures/cover")!!
        assertEquals("content://music/first", edit.target)
        session.beginPermission(edit)
        assertEquals(edit, session.finishPermission(true))
        assertNull(session.finishCoverPick("content://pictures/other"))
    }

    @Test fun cancellationsDiscardThePendingOperation() {
        val session = MusicTagWriteSession()
        session.beginCoverPick("content://music/first")
        assertNull(session.finishCoverPick(null))
        assertNull(session.finishCoverPick("content://pictures/late"))
        session.beginPermission(MusicTagWrite.Cover("content://music/first", "content://pictures/cover"))
        assertNull(session.finishPermission(false))
        assertNull(session.finishPermission(true))
    }
}
