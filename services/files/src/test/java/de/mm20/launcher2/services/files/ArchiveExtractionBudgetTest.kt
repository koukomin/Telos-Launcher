package de.mm20.launcher2.services.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.GZIPOutputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ArchiveExtractionBudgetTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun archive(name: String, vararg entries: Pair<String, Int>): File {
        val file = File(temporary.root, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (entry, size) ->
                zip.putNextEntry(ZipEntry(entry))
                zip.write(ByteArray(size) { 17 })
                zip.closeEntry()
            }
        }
        return file
    }

    private fun budget(cancel: CancelFlag = CancelFlag(), entries: Int = 20, file: Long = 1024, total: Long = 2048) =
        ArchiveExtractionBudget(cancel, entries, file, total, reserveBytes = 0)

    @Test fun unknownDeclaredSizeCannotBypassActualByteLimitOrReplaceExistingFile() {
        val target = File(temporary.root, "existing.txt").apply { writeText("keep me") }
        val limit = budget(file = 10)
        limit.begin(temporary.root)
        val input = ByteArrayInputStream(ByteArray(11))
        assertThrows(IOException::class.java) {
            limit.entry()
            limit.write(target, declaredSize = -1) { input.read(it) }
        }
        assertEquals("keep me", target.readText())
        assertEquals(listOf("existing.txt"), temporary.root.list()!!.toList())
    }

    @Test fun archiveTotalBytesAndEntryCountAreBounded() {
        val source = archive("data.zip", "a" to 900, "b" to 900, "c" to 900)
        val target = File(temporary.root, "extracted")
        assertThrows(IOException::class.java) {
            ArchiveFs(source).extractAll(target, budget(total = 1800)) {}
        }
        assertEquals(setOf("a", "b"), target.list()!!.toSet())
        val countTarget = File(temporary.root, "count")
        assertThrows(IOException::class.java) {
            ArchiveFs(source).extractAll(countTarget, budget(entries = 1)) {}
        }
        assertEquals(setOf("a"), countTarget.list()!!.toSet())
    }

    @Test fun archiveCancelDuringEntryKeepsExistingFileAndRemovesStagingFile() {
        val source = archive("data.zip", "large" to 256 * 1024)
        val target = temporary.newFolder("extract")
        val existing = File(target, "large").apply { writeText("existing") }
        val cancel = CancelFlag()
        assertThrows(IOException::class.java) {
            ArchiveFs(source).extractAll(target, budget(cancel, file = 1024 * 1024, total = 1024 * 1024)) {
                cancel.cancelled = true
            }
        }
        assertEquals("existing", existing.readText())
        assertEquals(setOf("large"), target.list()!!.toSet())
    }

    @Test fun comicsCountNonImageEntriesAndCleanOnlyTheirOwnPages() {
        val source = archive("book.cbz", "a.jpg" to 10, "ignored.txt" to 1, "b.jpg" to 20)
        val target = temporary.newFolder("pages")
        val previous = File(target, "a.jpg").apply { writeText("existing") }
        assertThrows(IOException::class.java) {
            ComicArchive.extract(source, "book.cbz", target, budget(entries = 2))
        }
        assertEquals("existing", previous.readText())
        assertEquals(setOf("a.jpg"), target.list()!!.toSet())
        val pages = ComicArchive.extract(source, "book.cbz", target, budget())
        assertEquals(2, pages.size)
        assertEquals("existing", previous.readText())
        assertTrue(pages.any { it.name == "a (1).jpg" })
    }

    @Test fun comicByteLimitRemovesPreviouslyExtractedPages() {
        val source = archive("book.cbz", "a.jpg" to 900, "b.jpg" to 900)
        val target = temporary.newFolder("pages")
        assertThrows(IOException::class.java) {
            ComicArchive.extract(source, "book.cbz", target, budget(total = 1500))
        }
        assertTrue(target.list()!!.isEmpty())
    }

    @Test fun unknownTotalLimitAndDiskReserveRejectBeforePublishing() {
        val root = temporary.newFolder("budget")
        val limit = budget(file = 16, total = 16)
        limit.begin(root)
        val first = ByteArrayInputStream(ByteArray(9))
        val second = ByteArrayInputStream(ByteArray(9))
        limit.entry()
        limit.write(File(root, "first"), -1) { first.read(it) }
        limit.entry()
        assertThrows(IOException::class.java) {
            limit.write(File(root, "second"), -1) { second.read(it) }
        }
        assertEquals(setOf("first"), root.list()!!.toSet())
        val noSpace = ArchiveExtractionBudget(CancelFlag(), reserveBytes = Long.MAX_VALUE)
        noSpace.begin(root)
        assertThrows(IOException::class.java) {
            noSpace.write(File(root, "no-space"), 1) { 0 }
        }
        assertEquals(setOf("first"), root.list()!!.toSet())
    }

    @Test fun implicitDirectoriesCannotBypassFolderLimit() {
        val root = temporary.newFolder("budget")
        assertThrows(IOException::class.java) {
            budget(entries = 1).also { it.begin(root) }.directory(File(root, "a/b"))
        }
        assertTrue(root.list()!!.isEmpty())
    }

    @Test fun extractionRootRejectsTraversalAndOutsideSymlinkTargets() {
        val root = temporary.newFolder("inside")
        val outside = temporary.newFolder("outside")
        val existing = File(outside, "keep").apply { writeText("unchanged") }
        val link = File(root, "link")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        val limit = budget()
        limit.begin(root)
        val bytes = ByteArrayInputStream(byteArrayOf(7))
        assertThrows(IOException::class.java) {
            limit.write(File(root, "../escape"), 1) { bytes.read(it) }
        }
        assertThrows(IOException::class.java) {
            limit.write(File(link, "keep"), 1) { bytes.read(it) }
        }
        assertThrows(IOException::class.java) {
            limit.directory(File(link, "new"))
        }
        assertEquals("unchanged", existing.readText())
        assertFalse(File(outside, "new").exists())
        assertFalse(File(temporary.root, "escape").exists())
        assertEquals(setOf("link"), root.list()!!.toSet())

        val source = archive("unsafe.zip", "../escape" to 10, "link/keep" to 10, "valid" to 10)
        ArchiveFs(source).extractAll(root, budget()) {}
        assertEquals("unchanged", existing.readText())
        assertFalse(File(temporary.root, "escape").exists())
        assertTrue(File(root, "valid").isFile)
    }

    @Test fun tarAndSevenZStillExtractOrdinaryFiles() {
        val tar = File(temporary.root, "data.tar")
        TarArchiveOutputStream(tar.outputStream()).use {
            it.putArchiveEntry(TarArchiveEntry("folder/page.jpg").apply { size = 3 })
            it.write(byteArrayOf(1, 2, 3))
            it.closeArchiveEntry()
        }
        val tarTarget = temporary.newFolder("tar")
        ArchiveFs(tar).extractAll(tarTarget, budget()) {}
        assertArrayEquals(byteArrayOf(1, 2, 3), File(tarTarget, "folder/page.jpg").readBytes())
        val comicTarget = temporary.newFolder("comic")
        assertArrayEquals(byteArrayOf(1, 2, 3), ComicArchive.extract(tar, "data.cbt", comicTarget, budget()).single().readBytes())

        val seven = File(temporary.root, "data.7z")
        SevenZOutputFile(seven).use {
            it.setContentCompression(SevenZMethod.COPY) // tiny fixture, no large LZMA dictionary in the 64MiB test JVM
            it.putArchiveEntry(SevenZArchiveEntry().apply { name = "page.jpg" })
            it.write(byteArrayOf(4, 5, 6))
            it.closeArchiveEntry()
        }
        val sevenTarget = temporary.newFolder("seven")
        ArchiveFs(seven).extractAll(sevenTarget, budget()) {}
        assertArrayEquals(byteArrayOf(4, 5, 6), File(sevenTarget, "page.jpg").readBytes())
        val sevenComic = temporary.newFolder("seven-comic")
        assertArrayEquals(byteArrayOf(4, 5, 6), ComicArchive.extract(seven, "data.cb7", sevenComic, budget()).single().readBytes())
    }

    @Test fun realGzipWithUnknownSizeHonoursActualByteLimit() {
        val gzip = File(temporary.root, "file.gz")
        GZIPOutputStream(gzip.outputStream()).use { it.write(ByteArray(2048)) }
        val target = temporary.newFolder("gzip")
        assertThrows(IOException::class.java) {
            ArchiveFs(gzip).extractAll(target, budget(file = 1024, total = 4096)) {}
        }
        assertTrue(target.list()!!.isEmpty())
    }

    @Test fun archiveWritingStreamsLargeFileAndCloseIsIdempotent() {
        val source = archive("data.zip", "large.bin" to 1)
        val buffer = ByteArray(128 * 1024) { (it % 239).toByte() }
        val iterations = 768 // 96 MiB without allocating a file-sized byte array
        val crc = CRC32()
        val out = ArchiveFs(source).openWrite("arc://archive!/large.bin")
        out.use { stream ->
            repeat(iterations) {
                stream.write(buffer)
                crc.update(buffer)
            }
        }
        out.close()
        ZipFile(source).use { zip ->
            val entry = zip.getEntry("large.bin")
            assertEquals(buffer.size.toLong() * iterations, entry.size)
            assertEquals(crc.value, entry.crc)
            assertEquals(1, zip.size())
        }
    }

    @Test fun archiveDoesNotCommitWhenOutputWriteFails() {
        val source = archive("data.zip", "large.bin" to 1)
        val out = ArchiveFs(source).openWrite("arc://archive!/large.bin")
        out.write(99)
        assertThrows(IndexOutOfBoundsException::class.java) { out.write(byteArrayOf(1), 0, 2) }
        out.close()
        ZipFile(source).use { zip ->
            assertEquals(17, zip.getInputStream(zip.getEntry("large.bin")).use { it.read() })
        }
    }
}
