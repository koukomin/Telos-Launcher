package de.mm20.launcher2.helper

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ResumableFileTransferTest {
    @Test fun danglingLinkStillReservesTheDestinationName() = fixture { src, dst ->
        val source = src.resolve("photo.jpg").apply { writeText("image") }
        val link = dst.resolve("photo.jpg").toPath()
        Files.createSymbolicLink(link, dst.resolve("missing").toPath())

        val plan = ResumableFileTransfer.plan(listOf(source), dst, false)
        ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> })

        assertTrue(Files.isSymbolicLink(link))
        assertEquals("image", dst.resolve("photo (1).jpg").readText())
    }

    @Test fun cancellationRemovesOwnedDirectoryMarkersAndKeepsCompletedFiles() = fixture { src, dst ->
        val selected = src.resolve("folder").apply { mkdir() }
        selected.resolve("photo").writeText("image")
        val plan = ResumableFileTransfer.plan(listOf(selected), dst, false)
        val folder = dst.resolve("folder").apply { mkdir() }
        val marker = folder.resolve(".telos-transfer-${plan.id}-0.owner").apply { createNewFile() }
        val partial = folder.resolve(".telos-transfer-${plan.id}-1.part").apply { writeText("ima") }
        val copied = folder.resolve("photo").apply { writeText("image") }

        ResumableFileTransfer.discardPartials(plan)

        assertFalse(marker.exists())
        assertFalse(partial.exists())
        assertEquals("image", copied.readText())
        assertEquals("image", selected.resolve("photo").readText())
    }

    @Test fun mixedSizeFilesRemainDistinctAcrossOneMove() = fixture { src, dst ->
        val contents = listOf(ByteArray(0), ByteArray(7) { 29 }, ByteArray(300_007) { (it % 251).toByte() })
        val sources = contents.mapIndexed { index, bytes -> src.resolve("$index.bin").apply { writeBytes(bytes) } }
        val plan = ResumableFileTransfer.plan(sources, dst, true)
        ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> })
        contents.forEachIndexed { index, expected ->
            assertArrayEquals(expected, dst.resolve("$index.bin").readBytes())
            assertFalse(sources[index].exists())
        }
    }
    private fun fixture(block: (java.io.File, java.io.File) -> Unit) {
        val root = Files.createTempDirectory("transfer-test").toFile()
        try { val src = root.resolve("source").apply { mkdir() }; val dst = root.resolve("destination").apply { mkdir() }; block(src, dst) }
        finally { root.deleteRecursively() }
    }
    @Test fun pausedFileResumesFromVerifiedPrefix() = fixture { src, dst ->
        val bytes = ByteArray(600_000) { (it % 251).toByte() }
        val source = src.resolve("sample").apply { writeBytes(bytes) }
        val plan = ResumableFileTransfer.plan(listOf(source), dst, false)
        var pause = false
        try { ResumableFileTransfer.execute(plan, { if (pause) throw ResumableFileTransfer.Paused() }, {}, { done, _ -> if (done > 130_000) pause = true }); fail() }
        catch (_: ResumableFileTransfer.Paused) { }
        assertFalse(dst.resolve("sample").exists())
        assertTrue(dst.listFiles().orEmpty().any { it.name.endsWith(".part") })
        ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> })
        assertArrayEquals(bytes, dst.resolve("sample").readBytes())
        assertArrayEquals(bytes, source.readBytes())
    }
    @Test fun changedSourceIsNeverDeletedOnMove() = fixture { src, dst ->
        val source = src.resolve("sample").apply { writeText("original") }
        val plan = ResumableFileTransfer.plan(listOf(source), dst, true)
        source.writeText("changed source")
        try { ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> }); fail() }
        catch (_: ResumableFileTransfer.SourceChanged) { }
        assertEquals("changed source", source.readText())
        assertFalse(dst.resolve("sample").exists())
    }
    @Test fun concurrentNewChildrenRemainInOriginalFolder() = fixture { src, dst ->
        src.resolve("old").writeText("old")
        val plan = ResumableFileTransfer.plan(listOf(src), dst, true)
        src.resolve("new").writeText("new")
        try { ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> }); fail() }
        catch (_: ResumableFileTransfer.OriginalRetained) { }
        assertEquals("new", src.resolve("new").readText())
        assertFalse(src.resolve("old").exists())
        assertEquals("old", dst.resolve("source/old").readText())
    }
    @Test fun newDestinationNeverOverwritten() = fixture { src, dst ->
        val source = src.resolve("sample").apply { writeText("source") }
        val plan = ResumableFileTransfer.plan(listOf(source), dst, true)
        dst.resolve("sample").writeText("keep")
        try { ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> }); fail() }
        catch (_: java.io.IOException) { }
        assertEquals("keep", dst.resolve("sample").readText())
        assertEquals("source", source.readText())
    }
    @Test fun mutatedResumePrefixFailsEvenWithSameSizeAndTimestamp() = fixture { src, dst ->
        val source = src.resolve("sample").apply { writeBytes(ByteArray(400_000) { 1 }) }
        val plan = ResumableFileTransfer.plan(listOf(source), dst, false)
        var pause = false
        try { ResumableFileTransfer.execute(plan, { if (pause) throw ResumableFileTransfer.Paused() }, {}, { _, _ -> pause = true }); fail() }
        catch (_: ResumableFileTransfer.Paused) { }
        val modified = source.lastModified()
        java.io.RandomAccessFile(source, "rw").use { it.write(2) }
        source.setLastModified(modified)
        try { ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> }); fail() }
        catch (_: ResumableFileTransfer.SourceChanged) { }
        assertTrue(source.exists()); assertFalse(dst.resolve("sample").exists())
    }
    @Test fun symbolicLinksCannotEscapeManifest() = fixture { src, dst ->
        val outside = src.parentFile.resolve("outside").apply { writeText("keep") }
        Files.createSymbolicLink(src.resolve("link").toPath(), outside.toPath())
        try { ResumableFileTransfer.plan(listOf(src), dst, true); fail() }
        catch (_: java.io.IOException) { }
        assertEquals("keep", outside.readText())
    }
    @Test fun publishedFileWithPreparedDigestRecoversAfterJournalInterruption() = fixture { src, dst ->
        val source = src.resolve("sample").apply { writeText("original") }
        val plan = ResumableFileTransfer.plan(listOf(source), dst, true)
        var prepared: String? = null
        try {
            ResumableFileTransfer.execute(plan, {}, {
                val entry = plan.entries.single()
                if (!entry.committed) prepared = entry.digest else throw java.io.IOException("Process interrupted before commit log")
            }, { _, _ -> }); fail()
        } catch (_: java.io.IOException) { }
        assertTrue(source.exists())
        assertEquals("original", dst.resolve("sample").readText())
        val restored = plan.copy(entries = plan.entries.map { it.copy(committed = false, digest = prepared) })
        ResumableFileTransfer.execute(restored, {}, {}, { _, _ -> })
        assertFalse(source.exists())
        assertEquals("original", dst.resolve("sample").readText())
    }
    @Test fun ownedDirectoryRecoversAfterJournalInterruption() = fixture { src, dst ->
        src.resolve("sample").writeText("original")
        val plan = ResumableFileTransfer.plan(listOf(src), dst, false)
        try {
            ResumableFileTransfer.execute(plan, {}, { throw java.io.IOException("Process interrupted after directory creation") }, { _, _ -> }); fail()
        } catch (_: java.io.IOException) { }
        val restored = plan.copy(entries = plan.entries.map { it.copy(committed = false) })
        ResumableFileTransfer.execute(restored, {}, {}, { _, _ -> })
        assertEquals("original", dst.resolve("source/sample").readText())
        assertFalse(dst.resolve("source").listFiles().orEmpty().any { it.name.endsWith(".owner") })
    }

    @Test fun selectedTopLevelSymbolicLinkIsRejectedBeforeCanonicalization() = fixture { src, dst ->
        val outside = src.parentFile.resolve("outside").apply { writeText("keep") }
        val link = src.resolve("link")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        try { ResumableFileTransfer.plan(listOf(link), dst, true); fail() }
        catch (_: java.io.IOException) { }
        assertEquals("keep", outside.readText()); assertTrue(Files.isSymbolicLink(link.toPath()))
        assertTrue(dst.listFiles().orEmpty().isEmpty())
    }

    @Test fun destinationCreatedAfterPreparedJournalIsNeverOverwritten() = fixture { src, dst ->
        val source = src.resolve("sample").apply { writeText("original") }
        val plan = ResumableFileTransfer.plan(listOf(source), dst, true)
        try {
            ResumableFileTransfer.execute(plan, {}, {
                if (!plan.entries.single().committed) dst.resolve("sample").writeText("concurrent writer")
            }, { _, _ -> })
            fail("publication replaced another writer")
        } catch (_: java.io.IOException) { }
        assertEquals("concurrent writer", dst.resolve("sample").readText())
        assertEquals("original", source.readText())
        assertFalse(plan.entries.single().committed)
        assertEquals("original", dst.listFiles()!!.single { it.name.endsWith(".part") }.readText())
    }

    @Test fun pauseDuringPublicationRetainsVerifiedStagingAndResumes() = fixture { src, dst ->
        val bytes = ByteArray(300_000) { (it % 251).toByte() }
        val source = src.resolve("sample").apply { writeBytes(bytes) }
        val plan = ResumableFileTransfer.plan(listOf(source), dst, true)
        var publishing = false
        var checks = 0
        try {
            ResumableFileTransfer.execute(plan, {
                if (publishing && ++checks == 3) throw ResumableFileTransfer.Paused()
            }, { if (!plan.entries.single().committed) publishing = true }, { _, _ -> })
            fail("pause ignored")
        } catch (_: ResumableFileTransfer.Paused) { }
        assertFalse(dst.resolve("sample").exists())
        assertArrayEquals(bytes, source.readBytes())
        assertArrayEquals(bytes, dst.listFiles()!!.single { it.name.endsWith(".part") }.readBytes())
        ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> })
        assertFalse(source.exists())
        assertArrayEquals(bytes, dst.resolve("sample").readBytes())
        assertFalse(dst.listFiles()!!.any { it.name.endsWith(".part") })
    }

    @Test fun incompletePublicationAfterPowerLossRetainsOriginalAndStaging() = fixture { src, dst ->
        val source = src.resolve("sample").apply { writeText("original") }
        val plan = ResumableFileTransfer.plan(listOf(source), dst, true)
        try {
            ResumableFileTransfer.execute(plan, {}, {
                dst.resolve("sample").writeText("partial")
                throw java.io.IOException("Simulated interruption after prepared journal")
            }, { _, _ -> })
            fail()
        } catch (_: java.io.IOException) { }
        try { ResumableFileTransfer.execute(plan, {}, {}, { _, _ -> }); fail("partial accepted") }
        catch (_: java.io.IOException) { }
        assertEquals("partial", dst.resolve("sample").readText())
        assertEquals("original", source.readText())
        assertEquals("original", dst.listFiles()!!.single { it.name.endsWith(".part") }.readText())
    }

}
