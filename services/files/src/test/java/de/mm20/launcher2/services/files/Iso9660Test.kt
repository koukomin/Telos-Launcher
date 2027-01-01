package de.mm20.launcher2.services.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Iso9660Test {

    private fun record(name: ByteArray, lba: Int, size: Int, isDir: Boolean, idLenOverride: Int? = null): ByteArray {
        val len = 33 + name.size + if (name.size % 2 == 0) 1 else 0
        val rec = ByteArray(len)
        rec[0] = len.toByte()
        ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN).putInt(2, lba).putInt(10, size)
        rec[18] = 124; rec[19] = 1; rec[20] = 1 // 2024-01-01
        rec[25] = if (isDir) 2 else 0
        rec[32] = (idLenOverride ?: name.size).toByte()
        name.copyInto(rec, 33)
        return rec
    }

    /** Minimal image: PVD at sector 16, root directory at 20, file data at 21. */
    private fun image(rootRecords: List<ByteArray>): File {
        val img = ByteArray(22 * 2048)
        img[16 * 2048] = 1 // primary volume descriptor
        record(byteArrayOf(0), lba = 20, size = 2048, isDir = true)
            .copyInto(img, 16 * 2048 + 156)
        img[17 * 2048] = 255.toByte() // volume descriptor terminator
        var offset = 20 * 2048
        for (rec in rootRecords) {
            rec.copyInto(img, offset)
            offset += rec.size
        }
        "hello".toByteArray().copyInto(img, 21 * 2048)
        return File.createTempFile("telos-test", ".iso").apply {
            writeBytes(img)
            deleteOnExit()
        }
    }

    @Test fun listsFilesAndSkipsDotEntries() {
        val file = image(
            listOf(
                record(byteArrayOf(0), lba = 20, size = 2048, isDir = true),
                record(byteArrayOf(1), lba = 20, size = 2048, isDir = true),
                record("HELLO.TXT;1".toByteArray(), lba = 21, size = 5, isDir = false),
            )
        )
        val iso = Iso9660(file)
        assertEquals(listOf("HELLO.TXT"), iso.items.map { it.path })
        assertFalse(iso.items.single().isDir)
        assertEquals("hello", iso.open("HELLO.TXT").use { it.readBytes().decodeToString() })
    }

    @Test fun corruptRecordsAndDirectoryCyclesDoNotCrash() {
        val file = image(
            listOf(
                record(byteArrayOf(0), lba = 20, size = 2048, isDir = true),
                // idLen claims far more than the record holds: skipped, parsing continues
                record("X".toByteArray(), lba = 21, size = 5, isDir = false, idLenOverride = 100),
                record("HELLO.TXT;1".toByteArray(), lba = 21, size = 5, isDir = false),
                // directory pointing back at the root: must not recurse forever
                record("LOOP".toByteArray(), lba = 20, size = 2048, isDir = true),
                // record shorter than the 34-byte minimum: stops this directory
                byteArrayOf(10, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            )
        )
        val paths = Iso9660(file).items.map { it.path }
        assertTrue("HELLO.TXT" in paths)
        assertTrue("LOOP" in paths)
        assertEquals(paths.size, paths.toSet().size)
    }
}
