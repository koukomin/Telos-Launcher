package de.mm20.launcher2.ui.media.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoEditorHistoryTest {
    @Test fun undoAndRedoRestoreTheExactSnapshotsInOrder() {
        val undone = photoHistoryMove(listOf("original", "crop"), emptyList(), "rotate")!!
        assertEquals("crop", undone.snapshot)
        assertEquals(listOf("original"), undone.remaining)
        assertEquals(listOf("rotate"), undone.opposite)
        val redone = photoHistoryMove(undone.opposite, undone.remaining, undone.snapshot)!!
        assertEquals("rotate", redone.snapshot)
        assertEquals(listOf("original", "crop"), redone.opposite)
        assertEquals(emptyList<String>(), redone.remaining)
    }

    @Test fun unavailableMovesDoNothingAndHistoryKeepsOnlyTheLatestThirty() {
        assertNull(photoHistoryMove(emptyList(), listOf("future"), "current"))
        val move = photoHistoryMove(listOf("previous"), (0..29).map(Int::toString), "current")!!
        assertEquals(30, move.opposite.size)
        assertEquals("1", move.opposite.first())
        assertEquals("current", move.opposite.last())
    }
}
