package de.mm20.launcher2.ui.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloaderPowerToolsTest {

    @Test
    fun classifyDownloadLink_recognizesAllTypes() {
        assertEquals(DownloadLinkKind.Magnet, DownloaderPowerTools.classifyDownloadLink("magnet:?xt=urn:btih:12345"))
        assertEquals(DownloadLinkKind.TorrentFile, DownloaderPowerTools.classifyDownloadLink("https://example.com/ubuntu.torrent"))
        assertEquals(DownloadLinkKind.HlsStream, DownloaderPowerTools.classifyDownloadLink("https://cdn.example.com/index.m3u8"))
        assertEquals(DownloadLinkKind.YouTubeMedia, DownloaderPowerTools.classifyDownloadLink("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(DownloadLinkKind.DirectHttp, DownloaderPowerTools.classifyDownloadLink("https://example.com/file.zip"))
    }

    @Test
    fun computeByteRanges_coversFullFileWithoutGaps() {
        val ranges = DownloaderPowerTools.computeByteRanges(1000L, 4)
        assertEquals(4, ranges.size)
        assertEquals(0L..249L, ranges[0])
        assertEquals(250L..499L, ranges[1])
        assertEquals(500L..749L, ranges[2])
        assertEquals(750L..999L, ranges[3])
    }

    @Test
    fun isWithinScheduleWindow_handlesNormalAndOvernightWindows() {
        assertTrue(DownloaderPowerTools.isWithinScheduleWindow(3, 2, 7))
        assertFalse(DownloaderPowerTools.isWithinScheduleWindow(8, 2, 7))
        assertTrue(DownloaderPowerTools.isWithinScheduleWindow(23, 22, 6))
        assertTrue(DownloaderPowerTools.isWithinScheduleWindow(4, 22, 6))
        assertFalse(DownloaderPowerTools.isWithinScheduleWindow(12, 22, 6))
    }

    @Test
    fun suggestedPostAction_mapsExtensions() {
        assertEquals(PostDownloadAction.InstallPackage, DownloaderPowerTools.suggestedPostAction("app.apkm"))
        assertEquals(PostDownloadAction.ExtractArchive, DownloaderPowerTools.suggestedPostAction("backup.zip"))
        assertEquals(PostDownloadAction.PlayMedia, DownloaderPowerTools.suggestedPostAction("video.mkv"))
    }
}
