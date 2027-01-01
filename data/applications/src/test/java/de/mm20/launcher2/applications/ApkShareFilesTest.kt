package de.mm20.launcher2.applications

import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException
import java.util.zip.ZipFile
import org.junit.Assert.*
import org.junit.Test

class ApkShareFilesTest {
    private inline fun fixture(block: (File) -> Unit) {
        val root = Files.createTempDirectory("apk-share-test").toFile()
        try { block(root) } finally { root.deleteRecursively() }
    }

    @Test fun missingOrUnlistedSplitsNeverBecomeSingleBaseShare() = fixture { root ->
        val base = File(root, "base.apk").apply { writeText("base") }
        val missing = File(root, "missing.apk")
        assertNull(prepareApkShare(root, "example", "1", base.path, listOf(missing.path), 1))
        assertNull(prepareApkShare(root, "example", "1", base.path, emptyList(), 1))
        assertNull(prepareApkShare(root, "example", "1", base.path, listOf(null), 1))
        assertNull(prepareApkShare(root, "example", "1", null, emptyList(), 0))
        assertFalse(File(root, "share").exists())
    }

    @Test fun completeBundlePreservesEveryPart() = fixture { root ->
        val base = File(root, "base.apk").apply { writeText("base") }
        val split = File(root, "split_abi.apk").apply { writeText("abi") }
        val other = File(root, "split_locale.apk").apply { writeText("locale") }
        val share = prepareApkShare(root, "example", "1", base.path, listOf(split.path, other.path), 2)!!
        assertEquals("application/zip", share.mime)
        ZipFile(share.file).use { zip ->
            assertEquals(3, zip.size())
            assertEquals("base", zip.getInputStream(zip.getEntry("base.apk")).bufferedReader().use { it.readText() })
            assertEquals("abi", zip.getInputStream(zip.getEntry("split_abi.apk")).bufferedReader().use { it.readText() })
            assertEquals("locale", zip.getInputStream(zip.getEntry("split_locale.apk")).bufferedReader().use { it.readText() })
        }
        val duplicate = File(File(root, "other").apply { mkdir() }, "base.apk").apply { writeText("different") }
        assertNull(prepareApkShare(root, "example", "1", base.path, listOf(duplicate.path), 1))
    }

    @Test fun concurrentOrRepeatedSameNameSharesNeverOverwriteEachOther() = fixture { root ->
        val personal = File(File(root, "personal").apply { mkdir() }, "base.apk").apply { writeText("personal") }
        val work = File(File(root, "work").apply { mkdir() }, "base.apk").apply { writeText("work") }
        val first = prepareApkShare(root, "example", "1", personal.path, emptyList(), 0)!!
        val second = prepareApkShare(root, "example", "1", work.path, emptyList(), 0)!!
        assertEquals("application/vnd.android.package-archive", first.mime)
        assertEquals(first.file.name, second.file.name)
        assertNotEquals(first.file.parentFile, second.file.parentFile)
        assertEquals("personal", first.file.readText())
        assertEquals("work", second.file.readText())
        first.discard()
        assertFalse(first.file.exists())
        assertTrue(second.file.exists())
    }

    @Test fun cancelledCopyDiscardsOnlyItsOwnIncompleteDirectory() = fixture { root ->
        val base = File(root, "base.apk").apply { writeBytes(ByteArray(200 * 1024)) }
        val keep = prepareApkShare(root, "example", "1", base.path, emptyList(), 0)!!
        var checks = 0
        try {
            prepareApkShare(root, "example", "1", base.path, emptyList(), 0) {
                if (++checks == 3) throw CancellationException("cancelled")
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) {}
        assertTrue(keep.file.exists())
        assertEquals(listOf(keep.file.parentFile), File(root, "share").listFiles()!!.toList())
    }

    @Test fun staleCleanupKeepsCurrentSharesAndUnrelatedCache() = fixture { root ->
        val shareRoot = File(root, "share").apply { mkdir() }
        val old = File(shareRoot, "apk-share-old").apply { mkdir(); File(this, "x.apk").writeText("old") }
        val recent = File(shareRoot, "apk-share-recent").apply { mkdir(); File(this, "x.apk").writeText("recent") }
        val unrelated = File(shareRoot, "unrelated").apply { mkdir(); File(this, "x").writeText("keep") }
        val now = System.currentTimeMillis()
        assertTrue(old.setLastModified(now - 8L * 24 * 60 * 60 * 1000))
        assertTrue(unrelated.setLastModified(now - 8L * 24 * 60 * 60 * 1000))
        pruneExpiredApkShares(shareRoot, now)
        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertTrue(unrelated.exists())
    }
}
