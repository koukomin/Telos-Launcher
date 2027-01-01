package de.mm20.launcher2.data.store.installer

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BoundedBundleArchiveTest {
    @get:Rule val folder = TemporaryFolder()

    private fun zip(vararg entries: Pair<String, ByteArray>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { output ->
            for ((name, bytes) in entries) {
                output.putNextEntry(ZipEntry(name))
                output.write(bytes)
                output.closeEntry()
            }
        }
    }

    private fun reject(file: File, failure: BundleArchiveFailure, limits: BundleArchiveLimits = SAFE_BUNDLE_LIMITS) {
        assertEquals(failure, assertThrows(BundleArchiveException::class.java) {
            BoundedBundleArchive.open(file, limits).close()
        }.failure)
    }

    @Test fun rejectsTraversalAbsoluteBackslashAndCaseCollisionsBeforeExtraction() {
        for (name in listOf("../base.apk", "/base.apk", "a\\base.apk", "C:/base.apk", "a/../base.apk", "a//base.apk")) {
            reject(zip(name to byteArrayOf(1)), BundleArchiveFailure.Unsafe)
        }
        reject(zip("base.apk" to byteArrayOf(1), "BASE.apk" to byteArrayOf(2)), BundleArchiveFailure.Unsafe)
        reject(zip("a" to byteArrayOf(1), "a/base.apk" to byteArrayOf(2)), BundleArchiveFailure.Unsafe)
    }

    @Test fun rejectsUnixSymlinkFromCentralDirectoryEvenIfNotExtracted() {
        val file = folder.newFile()
        ZipArchiveOutputStream(file).use { output ->
            val link = ZipArchiveEntry("ignored-link").apply { unixMode = 0xa1ff }
            output.putArchiveEntry(link)
            output.write("../outside".toByteArray())
            output.closeArchiveEntry()
        }
        reject(file, BundleArchiveFailure.Unsafe)
    }

    @Test fun differentInputPathsNeverAliasAndDestinationIsExclusive() {
        val file = zip("a_b.apk" to byteArrayOf(1), "a/b.apk" to byteArrayOf(2))
        val privateDir = folder.newFolder()
        BoundedBundleArchive.open(file).use { archive ->
            val one = archive.extract(archive.entries[0], privateDir, "split_0.apk") {}
            val two = archive.extract(archive.entries[1], privateDir, "split_1.apk") {}
            assertArrayEquals(byteArrayOf(1), one.readBytes())
            assertArrayEquals(byteArrayOf(2), two.readBytes())
            assertThrows(java.nio.file.FileAlreadyExistsException::class.java) {
                archive.extract(archive.entries[1], privateDir, "split_0.apk") {}
            }
            assertArrayEquals(byteArrayOf(1), one.readBytes())
        }
    }

    @Test fun countAndCentralCountLieRejectedBeforeIndexing() {
        val file = zip("one.apk" to byteArrayOf(1), "two.apk" to byteArrayOf(2))
        reject(file, BundleArchiveFailure.Limit, BundleArchiveLimits(maxEntries = 1))
        val bytes = file.readBytes()
        // java.util.zip writes an EOCD with no comment for this fixture.
        val eocd = bytes.size - 22
        bytes[eocd + 8] = 1
        bytes[eocd + 10] = 1
        file.writeBytes(bytes)
        reject(file, BundleArchiveFailure.Invalid)
    }

    @Test fun compressedExpansionAndAggregateMetadataBudgetAreBounded() {
        val bomb = zip("base.apk" to ByteArray(100_000))
        val privateDir = folder.newFolder()
        BoundedBundleArchive.open(bomb, BundleArchiveLimits(maxFileBytes = 1_000)).use { archive ->
            assertEquals(BundleArchiveFailure.Limit, assertThrows(BundleArchiveException::class.java) {
                archive.extract(archive.entries.single(), privateDir, "split_0.apk") {}
            }.failure)
            assertFalse(File(privateDir, "split_0.apk").exists())
        }

        // Even when metadata alone fits, it consumes the same uncompressed aggregate budget.
        val file = zip("info.json" to "123456".toByteArray(), "base.apk" to ByteArray(8))
        BoundedBundleArchive.open(file, BundleArchiveLimits(maxExtractedBytes = 12)).use { archive ->
            assertEquals("123456", archive.metadata(archive.entries[0]) {})
            assertEquals(BundleArchiveFailure.Limit, assertThrows(BundleArchiveException::class.java) {
                archive.extract(archive.entries[1], privateDir, "split_0.apk") {}
            }.failure)
            assertFalse(File(privateDir, "split_0.apk").exists())
        }
        assertEquals(BundleArchiveFailure.Limit, assertThrows(BundleArchiveException::class.java) {
            copyBundleBytes(ByteArrayInputStream(ByteArray(65_537)), ByteArrayOutputStream(), 65_536)
        }.failure)
    }

    @Test fun actualInflationOrCrcRejectsForgedAnnouncedSize() {
        val file = zip("base.apk" to ByteArray(100_000))
        val bytes = file.readBytes()
        val central = (0 until bytes.size - 4).first {
            bytes[it] == 0x50.toByte() && bytes[it + 1] == 0x4b.toByte() &&
                bytes[it + 2] == 0x01.toByte() && bytes[it + 3] == 0x02.toByte()
        }
        // Lie about the advertised uncompressed size, without altering the compressed stream.
        bytes[central + 24] = 8
        bytes[central + 25] = 0
        bytes[central + 26] = 0
        bytes[central + 27] = 0
        file.writeBytes(bytes)
        val privateDir = folder.newFolder()
        assertThrows(java.io.IOException::class.java) {
            BoundedBundleArchive.open(file, BundleArchiveLimits(maxFileBytes = 1_000)).use { archive ->
                archive.extract(archive.entries.single(), privateDir, "split_0.apk") {}
            }
        }
        assertFalse(File(privateDir, "split_0.apk").exists())
    }

    @Test fun cancellationDeletesOnlyNewPrivateOutput() {
        val file = zip("base.apk" to ByteArray(100_000))
        val privateDir = folder.newFolder()
        BoundedBundleArchive.open(file).use { archive ->
            assertThrows(CancellationException::class.java) {
                archive.extract(archive.entries.single(), privateDir, "split_0.apk") { throw CancellationException() }
            }
        }
        assertFalse(File(privateDir, "split_0.apk").exists())
    }

    @Test fun obbMustMatchExactPackageAndSafeCanonicalPath() {
        val name = "main.12.org.example.obb"
        assertEquals(name, safeObbName(name, "org.example"))
        assertEquals(name, safeObbName("Android/obb/org.example/" + name, "org.example"))
        assertNull(safeObbName("Android/obb/org.other/" + name, "org.example"))
        assertNull(safeObbName("../" + name, "org.example"))
        assertNull(safeObbName("main.12.org.other.obb", "org.example"))
        assertNull(safeObbName("main.abc.org.example.obb", "org.example"))
        assertNull(safeObbName(name, "../org.example"))
    }
    @Test fun splitMetadataRequiresExactPackageVersionAndCompleteCurrentSignerSet() {
        val base = BundleApkIdentity("org.example", 42, setOf("a", "b"))
        assertEquals(BundleSplitEvidence.Match, compareBundleSplit(base, base.copy(currentSigners = setOf("b", "a"))))
        assertEquals(BundleSplitEvidence.Mismatch, compareBundleSplit(base, base.copy(packageName = "org.other")))
        assertEquals(BundleSplitEvidence.Mismatch, compareBundleSplit(base, base.copy(versionCode = 43)))
        assertEquals(BundleSplitEvidence.Mismatch, compareBundleSplit(base, base.copy(currentSigners = setOf("a"))))
        assertEquals(BundleSplitEvidence.Mismatch, compareBundleSplit(base, base.copy(currentSigners = setOf("a", "c"))))
        assertEquals(BundleSplitEvidence.Unknown, compareBundleSplit(base, base.copy(currentSigners = emptySet())))
        assertEquals(BundleSplitEvidence.Unknown, compareBundleSplit(base, null))
    }
    @Test fun rootObbFallbackRequiresAnExplicitUnchangedRootChoice() {
        assertTrue(ApkBundleParser.mayUseRootForObb("root", "root"))
        for (other in listOf("session", "shizuku", "external:installer", "unknown", "")) {
            assertFalse(ApkBundleParser.mayUseRootForObb(other, other))
            assertFalse(ApkBundleParser.mayUseRootForObb(other, "root"))
            assertFalse(ApkBundleParser.mayUseRootForObb("root", other))
        }
    }
}
