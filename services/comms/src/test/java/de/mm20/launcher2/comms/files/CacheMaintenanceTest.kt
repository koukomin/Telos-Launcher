package de.mm20.launcher2.comms.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CacheMaintenanceTest {
    @get:Rule val temp = TemporaryFolder()
    private val now = System.currentTimeMillis()
    private fun sample(path: String, days: Int): File = File(temp.root, path).apply {
        parentFile.mkdirs()
        writeText("test")
        check(setLastModified(now - days * 86_400_000L))
    }

    @Test fun prunesInterruptedOwnedDownloadsOnly() {
        val base = "remote_previews/" + "a".repeat(64)
        val old = sample("$base.pdf.part", 9)
        val active = sample("$base.jpg.part", 0)
        val unrelated = sample("remote_previews/notes.pdf.part", 9)
        val thumb = sample("viewer-thumb-aB12.zip", 9)
        CacheMaintenance.prune(temp.root, 1024L, now)
        assertFalse(old.exists())
        assertFalse(thumb.exists())
        assertTrue(active.exists())
        assertTrue(unrelated.exists())
    }

    @Test fun protectsRecoveryAndPersonalFiles() {
        val keep = listOf("doc_undo/a.bak", "pdftools/out/r_1.pdf", "floating_launcher_dock/x.apk",
            "mms/in_1.dat", "backup/settings.json", "subtitles/import-movie.srt", "torrent/x.mp4",
            "document-scanner/scan.jpg", "lyrics/notes.txt", "telos-video-export-1.mp4", "store-handoff/x.apk",
            "message_draft_restore/a", "trimmed_clips/a.mp4", "share/notes.txt", "lyrics/extra/notes.txt")
            .map { sample(it, 30) }
        assertEquals(0L, CacheMaintenance.prune(temp.root, 1, now))
        keep.forEach { assertEquals("test", it.readText()) }
    }

    @Test fun oldestFirstWithinEachBudgetAndRecentFilesSurvive() {
        val oldest = sample("file-thumbs/a.jpg", 4)
        val recent = sample("file-thumbs/b.jpg", 0)
        val independent = sample("photos/clean_1.jpg", 3)
        assertEquals(4L, CacheMaintenance.prune(temp.root, 4, now))
        assertFalse(oldest.exists())
        assertTrue(recent.exists() && independent.exists())
        assertEquals(0L, CacheMaintenance.prune(temp.root, 4, now))
    }

    @Test fun externalVolumeOnlyExpiresPrecache() {
        val local = sample("camera-export1.tmp", 9)
        sample("stremio-precache/0123456789abcdef01234567.cache", 9)
        assertEquals(4L, CacheMaintenance.prune(temp.root, 100, now, true))
        assertTrue(local.exists())
        assertEquals(4L, CacheMaintenance.prune(temp.root, 100, now))
    }

    @Test fun viewerCopiesAndPagesShareOneBudget() {
        val copy = sample("doc_view/123_book.cbz", 3)
        val page = sample("doc_view/comic_123_book.cbz/page.JPG", 5)
        val keep = sample("doc_view/comic_123_book.cbz/notes.txt", 30)
        check(page.parentFile.setLastModified(now - 3 * 86_400_000L))
        assertEquals(4L, CacheMaintenance.prune(temp.root, 4, now))
        assertFalse(page.exists())
        assertTrue(copy.exists() && keep.exists())
    }

    @Test fun manualCleanupRejectsUnknownFilesAndNestedLookalikes() {
        assertTrue(CacheMaintenance.manualCandidate(temp.root, sample("file-thumbs/af.jpg", 2)))
        for (path in listOf("lyrics/notes.txt", "backup/file-thumbs/af.jpg", "file-thumbs/family.jpg")) {
            assertFalse(CacheMaintenance.manualCandidate(temp.root, sample(path, 2)))
        }
    }

    @Test fun activeRootOutputsAreNeverManualCleanupCandidates() {
        for (path in listOf("telos-bracket7.jpg", "camera-export2.tmp", "scrubbed_1.jpg", "viewer-thumb-1.zip")) {
            assertFalse(CacheMaintenance.manualCandidate(temp.root, sample(path, 0)))
        }
        assertTrue(CacheMaintenance.manualCandidate(temp.root, sample("user_playlists_cache-7.json", 1)))
    }

    @Test fun expiredMixedSuffixesOnlyMatchOwnedOutputs() {
        sample("telos-bracket7aB9.jpg", 10)
        sample("camera-export_a8D.tmp", 10)
        val keep = sample("camera-export_a8D.jpg", 10)
        assertEquals(8L, CacheMaintenance.prune(temp.root, 100, now))
        assertTrue(keep.exists())
    }

    @Test fun externalVolumeNeverPrunesCameraOrOtherCaches() {
        val camera = sample("camera-export123.tmp", 10)
        val photo = sample("file-thumbs/af.jpg", 10)
        val movie = sample("stremio-precache/" + "a".repeat(24) + ".cache", 10)
        assertEquals(4L, CacheMaintenance.prune(temp.root, 1, now, external = true))
        assertTrue(camera.exists() && photo.exists())
        assertFalse(movie.exists())
    }

    @Test fun folderPopulatedAfterScanSurvivesCleanup() {
        val folder = temp.newFolder("downloads")
        val photo = File(folder, "new.jpg").apply { writeText("photo") }
        assertFalse(CacheMaintenance.deleteEmptyFolder(folder))
        assertEquals("photo", photo.readText())
        assertFalse(CacheMaintenance.deleteEmptyFolder(photo))
        assertTrue(CacheMaintenance.deleteEmptyFolder(temp.newFolder("empty")))
    }

    @Test fun cameraStagingOnlyExpiresGeneratedIds() {
        val active = sample("telos-capture-${java.util.UUID.randomUUID()}.jpg", 0)
        val old = sample("telos-capture-${java.util.UUID.randomUUID()}.jpg", 9)
        val keep = sample("telos-capture-family.jpg", 9)
        assertFalse(CacheMaintenance.manualCandidate(temp.root, active))
        assertEquals(4L, CacheMaintenance.prune(temp.root, 1, now))
        assertTrue(active.exists() && keep.exists())
        assertFalse(old.exists())
    }

    @Test fun expiredStreamStagingIsScopedToOwnedFiles() {
        sample("stremio-precache/precache-123.part", 9)
        val active = sample("stremio-precache/precache-456.part", 0)
        val keep = sample("stremio-precache/download.part", 10)
        assertEquals(4L, CacheMaintenance.prune(temp.root, 1, now, external = true))
        assertTrue(active.exists() && keep.exists())
    }
}
