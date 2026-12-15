package de.mm20.launcher2.applock

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IntruderPhotoOwnershipTest {
    @get:Rule val temporary = TemporaryFolder()
    private val bytes = "captured image".toByteArray()

    @Test
    fun `records survive reopening and lost records do not establish ownership`() {
        val directory = temporary.newFolder("ownership")
        val capture = IntruderPhotoOwnership.Capture("root", "folder", "content://photo", 42L, bytes.size.toLong(), intruderPhotoDigest(bytes))
        val index = IntruderPhotoOwnership(directory)
        index.recordFolder("root", "folder", "Telos folder")
        index.recordCapture(capture)
        index.recordMarker("folder", "content://marker")
        val reopened = IntruderPhotoOwnership(directory)
        assertEquals("folder", reopened.folder("root"))
        assertEquals("Telos folder", reopened.folderName("root"))
        assertEquals(capture, reopened.capture(capture.uri))
        assertEquals("content://marker", reopened.marker("folder"))
        directory.listFiles()!!.forEach { it.delete() }
        assertNull(reopened.folder("root"))
        assertNull(reopened.capture(capture.uri))
        assertNull(reopened.marker("folder"))
    }

    @Test
    fun `a reused uri with changed or truncated bytes is not verified`() {
        val capture = IntruderPhotoOwnership.Capture("root", "folder", "content://photo", 42L, bytes.size.toLong(), intruderPhotoDigest(bytes))
        assertTrue(matchesIntruderPhoto(ByteArrayInputStream(bytes), capture))
        assertFalse(matchesIntruderPhoto(ByteArrayInputStream("other content!!".toByteArray()), capture))
        assertFalse(matchesIntruderPhoto(ByteArrayInputStream(bytes.dropLast(1).toByteArray()), capture))
        assertFalse(matchesIntruderPhoto(null, capture))
        assertFalse(matchesIntruderPhoto(object : InputStream() {
            override fun read(): Int = throw IOException("unreadable")
        }, capture))
        assertFalse(matchesIntruderPhoto(object : InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        }, capture))
    }

    @Test
    fun `only new provider child ids are accepted`() {
        val before = mapOf("existing" to IntruderDocumentInfo("other.jpg", "image/jpeg"))
        val after = before + ("new" to IntruderDocumentInfo("new.jpg", "image/jpeg"))
        assertTrue(isNewIntruderDocument(before, after, "parent", "new", "new.jpg", "image/jpeg"))
        assertFalse(isNewIntruderDocument(before, after, "parent", "existing", "other.jpg", "image/jpeg"))
        assertFalse(isNewIntruderDocument(before, before, "parent", "new", "new.jpg", "image/jpeg"))
        assertFalse(isNewIntruderDocument(null, after, "parent", "new", "new.jpg", "image/jpeg"))
        assertFalse(isNewIntruderDocument(before, null, "parent", "new", "new.jpg", "image/jpeg"))
        assertFalse(isNewIntruderDocument(before, after, "parent", "parent", "new.jpg", "image/jpeg"))
        assertFalse(isNewIntruderDocument(before, after, "parent", "new", "wrong.jpg", "image/jpeg"))
        assertFalse(isNewIntruderDocument(before, after, "parent", "new", "new.jpg", "text/plain"))
    }

    @Test
    fun `only tracked captures beyond retention are eligible`() {
        assertFalse(isExpiredManagedIntruderPhoto(false, 1, 10))
        assertFalse(isExpiredManagedIntruderPhoto(true, 0, 10))
        assertFalse(isExpiredManagedIntruderPhoto(true, 10, 10))
        assertTrue(isExpiredManagedIntruderPhoto(true, 9, 10))
    }

    @Test
    fun `shared folder includes only matching recorded captures`() {
        val directory = temporary.newFolder("shared-index")
        val index = IntruderPhotoOwnership(directory)
        val capture = IntruderPhotoOwnership.Capture("root", "managed", "owned", 42L, bytes.size.toLong(), intruderPhotoDigest(bytes))
        index.recordCapture(capture)
        fun verified(uri: String, root: String = "root", folder: String = "managed", content: ByteArray = bytes) =
            verifiedIntruderPhoto(index, root, folder, uri) { matchesIntruderPhoto(ByteArrayInputStream(content), it) }
        assertEquals(capture, verified("owned"))
        assertNull(verified("unrelated"))
        assertNull(verified("owned", root = "other-root"))
        assertNull(verified("owned", folder = "other-folder"))
        assertNull(verified("owned", content = "modified".toByteArray()))
        directory.listFiles()!!.forEach { it.delete() }
        assertNull(verified("owned"))
    }

    @Test
    fun `changed ownership cancels a pending delete-all`() = runBlocking {
        val deleted = mutableListOf<Pair<String, Boolean>>()
        val expected = listOf("photo" to true)
        val current = listOf("photo" to false)
        assertFalse(deleteIntruderPhotosIfUnchanged(expected, { current }, { it }) { deleted.add(it) })
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `failed index creation does not claim a file`() {
        val blocked = temporary.newFile("not-a-directory")
        val index = IntruderPhotoOwnership(blocked)
        val capture = IntruderPhotoOwnership.Capture("root", "folder", "photo", 42L, bytes.size.toLong(), intruderPhotoDigest(bytes))
        var failed = false
        try { index.recordCapture(capture) } catch (_: IOException) { failed = true }
        assertTrue(failed)
        assertNull(index.capture("photo"))
    }
}
