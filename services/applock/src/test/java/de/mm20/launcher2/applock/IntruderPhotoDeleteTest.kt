package de.mm20.launcher2.applock

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IntruderPhotoDeleteTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `document directories are excluded from the photo list`() {
        assertFalse(isIntruderPhotoDocument("vnd.android.document/directory"))
        assertTrue(isIntruderPhotoDocument("image/jpeg"))
        assertTrue(isIntruderPhotoDocument(null))
    }

    @Test
    fun `only private directory children can be deleted`() {
        val root = temporary.newFolder("private")
        val photo = File(root, "photo.jpg").apply { writeText("photo") }
        val outside = temporary.newFile("outside.jpg")
        assertFalse(deleteInternalIntruderPhoto(root, outside.path))
        assertTrue(outside.exists())
        assertTrue(deleteInternalIntruderPhoto(root, photo.path))
        assertFalse(photo.exists())
    }

    @Test
    fun `changed folder or new capture cancels delete all`() = runBlocking {
        val deleted = mutableListOf<String>()
        for (current in listOf(listOf("new-folder-photo"), listOf("visible", "new-capture"), emptyList())) {
            assertFalse(deleteIntruderPhotosIfUnchanged(listOf("visible"), { current }, { it }) { deleted.add(it) })
        }
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `unchanged list deletes its entries regardless of ordering`() = runBlocking {
        val deleted = mutableListOf<String>()
        assertTrue(deleteIntruderPhotosIfUnchanged(listOf("one", "two"), { listOf("two", "one") }, { it }) { deleted.add(it) })
        assertEquals(listOf("two", "one"), deleted)
    }
}
