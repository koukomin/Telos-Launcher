package de.mm20.launcher2.ui.screenshot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PartialScreenshotFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun eachCaptureKeepsItsOwnImageUntilItsEditorCloses() {
        val first = reservePartialScreenshot(folder.root).apply { writeText("first") }
        val second = reservePartialScreenshot(folder.root).apply { writeText("second") }
        assertNotEquals(first, second)
        assertEquals("first", findPartialScreenshot(folder.root, first.absolutePath)?.readText())
        findPartialScreenshot(folder.root, first.absolutePath)?.delete()
        assertNull(findPartialScreenshot(folder.root, first.absolutePath))
        assertEquals("second", findPartialScreenshot(folder.root, second.absolutePath)?.readText())
    }

    @Test fun theEditorWillNotTakeOwnershipOfFilesOutsideItsCaptureDirectory() {
        val unrelated = folder.newFile("partial_other.png")
        assertNull(findPartialScreenshot(folder.root, unrelated.absolutePath))
    }
}
