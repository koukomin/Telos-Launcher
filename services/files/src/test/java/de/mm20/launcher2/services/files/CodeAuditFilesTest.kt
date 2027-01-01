package de.mm20.launcher2.services.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CodeAuditFilesTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun zipOf(name: String, entries: List<Pair<String, ByteArray>>): File {
        val file = File(temporary.root, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((entryName, bytes) in entries) {
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    @Test fun comicPagesWithSameBasenameDoNotOverwriteEachOther() {
        val comic = zipOf(
            "book.cbz",
            listOf("a/001.jpg" to byteArrayOf(1), "b/001.jpg" to byteArrayOf(2), "b/002.jpg" to byteArrayOf(3)),
        )
        val out = File(temporary.root, "pages")
        val pages = ComicArchive.extract(comic, "book.cbz", out)
        assertEquals(3, pages.size)
        assertEquals(3, pages.map { it.name }.distinct().size)
        assertEquals(setOf(1, 2, 3), pages.map { it.readBytes()[0].toInt() }.toSet())
    }

    @Test fun comicFirstImageHonoursByteLimit() {
        val comic = zipOf("book.cbz", listOf("001.jpg" to ByteArray(2048)))
        assertNull(ComicArchive.firstImageBytes(comic, "book.cbz", maxBytes = 1024))
        assertEquals(2048, ComicArchive.firstImageBytes(comic, "book.cbz", maxBytes = 4096)?.size)
    }

    @Test fun naturalSortHandlesLongDigitRuns() {
        val sorted = listOf("page10000000000.jpg", "page9999999999.jpg", "page2.jpg")
            .sortedWith(ComicArchive.naturalName)
        assertEquals(listOf("page2.jpg", "page9999999999.jpg", "page10000000000.jpg"), sorted)
    }

    @Test fun unzipCancelRemovesPartialFile() {
        val archive = zipOf("data.zip", listOf("big.bin" to ByteArray(512 * 1024)))
        val target = File(temporary.root, "out")
        val cancel = CancelFlag()
        try {
            FsOps.unzip(archive, target, cancel) { cancel.cancelled = true }
            fail("Cancellation ignored")
        } catch (_: IOException) {
        }
        assertFalse(File(target, "big.bin").exists())
    }

    @Test fun unzipSkipsEntriesOutsideTarget() {
        val archive = zipOf("evil.zip", listOf("../evil.txt" to byteArrayOf(1), "ok.txt" to byteArrayOf(2)))
        val target = File(temporary.root, "safe")
        FsOps.unzip(archive, target, CancelFlag()) {}
        assertFalse(File(temporary.root, "evil.txt").exists())
        assertTrue(File(target, "ok.txt").isFile)
    }
}
