package de.mm20.launcher2.ui.downloads

import java.util.Locale

enum class DownloadLinkKind {
    Magnet,
    TorrentFile,
    HlsStream,
    YouTubeMedia,
    DirectHttp,
    Unsupported,
}

enum class PostDownloadAction {
    InstallPackage,
    ExtractArchive,
    PlayMedia,
    None,
}

/**
 * 2026 Power Tools for Telos Downloader:
 * - Smart clipboard link classifier (Magnet, Torrent, HLS, YouTube, HTTP)
 * - Segmented multi-connection HTTP byte-range planner
 * - Overnight-safe download schedule window checker
 * - Post-download action classifier (Telos Package Installer, Archive extract, Media player)
 */
object DownloaderPowerTools {

    fun classifyDownloadLink(raw: String): DownloadLinkKind {
        val text = raw.trim()
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("magnet:?") -> DownloadLinkKind.Magnet
            lower.startsWith("https://") || lower.startsWith("http://") -> {
                val path = lower.substringBefore('?').substringBefore('#')
                when {
                    path.endsWith(".torrent") -> DownloadLinkKind.TorrentFile
                    path.endsWith(".m3u8") || path.endsWith(".mpd") -> DownloadLinkKind.HlsStream
                    lower.contains("youtube.com/watch") || lower.contains("youtu.be/") -> DownloadLinkKind.YouTubeMedia
                    else -> DownloadLinkKind.DirectHttp
                }
            }
            else -> DownloadLinkKind.Unsupported
        }
    }

    /** Splits [totalBytes] into [segments] inclusive byte ranges for parallel HTTP range requests. */
    fun computeByteRanges(totalBytes: Long, segments: Int): List<LongRange> {
        if (totalBytes <= 0L) return emptyList()
        val count = segments.coerceIn(1, 16)
        if (count == 1 || totalBytes < count) return listOf(0L until totalBytes)
        val chunkSize = totalBytes / count
        return buildList(count) {
            var start = 0L
            for (i in 0 until count) {
                val end = if (i == count - 1) totalBytes - 1L else (start + chunkSize - 1L)
                add(start..end)
                start = end + 1L
            }
        }
    }

    /** Returns true if [currentHour] (0..23) falls inside [startHour, endHour), supporting overnight windows. */
    fun isWithinScheduleWindow(currentHour: Int, startHour: Int, endHour: Int): Boolean {
        val h = currentHour.coerceIn(0, 23)
        val s = startHour.coerceIn(0, 23)
        val e = endHour.coerceIn(0, 23)
        return if (s <= e) h in s until e else (h >= s || h < e)
    }

    fun suggestedPostAction(fileName: String): PostDownloadAction {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".apk") || lower.endsWith(".apks") || lower.endsWith(".apkm") || lower.endsWith(".xapk") ->
                PostDownloadAction.InstallPackage
            lower.endsWith(".zip") || lower.endsWith(".7z") || lower.endsWith(".tar.gz") || lower.endsWith(".rar") ->
                PostDownloadAction.ExtractArchive
            lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".mp3") || lower.endsWith(".m4a") ->
                PostDownloadAction.PlayMedia
            else -> PostDownloadAction.None
        }
    }
}
