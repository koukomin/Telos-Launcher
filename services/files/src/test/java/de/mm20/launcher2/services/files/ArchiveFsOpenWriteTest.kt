package de.mm20.launcher2.services.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipFile

class ArchiveFsOpenWriteTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun newArchive(): File {
        val archive = File(temporary.root, "archive.zip")
        // Construct the fixture with the same ZIP writer used by ArchiveFs. This
        // writes a fixed local seed file; no member name is used as a filesystem path.
        val seed = temporary.newFile("seed.txt").apply { writeText("seed") }
        net.lingala.zip4j.ZipFile(archive).use { it.addFile(seed) }
        return archive
    }

    private fun entryCrc(archive: File, name: String): Long {
        val crc = CRC32()
        ZipFile(archive).use { zip ->
            val entry = zip.getEntry(name) ?: throw AssertionError("Missing entry $name")
            zip.getInputStream(entry).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    crc.update(buffer, 0, read)
                }
            }
        }
        return crc.value
    }

    @Test
    fun openWriteStoresLargeEntryAndDoubleCloseIsNoOp() {
        val archive = newArchive()
        val chunk = ByteArray(64 * 1024) { (it % 251).toByte() }
        val expected = CRC32()
        val out = ArchiveFs(archive).openWrite("arc://archive.zip!/dir/big.bin")
        repeat(96) { // 6 MiB, written in chunks like Fs.copyAcross does
            out.write(chunk)
            expected.update(chunk)
        }
        out.close()
        out.close() // idempotent: must not store again or fail on the deleted temp file
        assertEquals(expected.value, entryCrc(archive, "dir/big.bin"))
        ZipFile(archive).use { zip ->
            assertEquals(1, zip.entries().toList().count { it.name == "dir/big.bin" })
        }
    }

    @Test
    fun openWriteReplacesExistingEntry() {
        val archive = newArchive()
        ArchiveFs(archive).openWrite("arc://archive.zip!/seed.txt").use { it.write("new".toByteArray()) }
        val expected = CRC32().apply { update("new".toByteArray()) }
        assertEquals(expected.value, entryCrc(archive, "seed.txt"))
        ZipFile(archive).use { zip ->
            assertEquals(1, zip.entries().toList().count { it.name == "seed.txt" })
        }
    }

    @Test
    fun failedStoreThrowsInsteadOfSilentlyLosingTheEntry() {
        val archive = newArchive()
        val out = ArchiveFs(archive).openWrite("arc://archive.zip!/lost.bin")
        out.write("data".toByteArray())
        // The archive can no longer be written: it has been replaced by a directory.
        archive.delete()
        archive.mkdir()
        assertThrows(IOException::class.java) { out.close() }
        out.close() // still idempotent after a failed close
    }
}
