package de.mm20.launcher2.ui.webapp

import java.util.Locale

enum class SniffedMediaKind {
    Video,
    HlsStream,
    Audio,
}

data class SniffedMedia(
    val url: String,
    val kind: SniffedMediaKind,
)

/**
 * 2026 Power Tools for Ermis (Telos Browser):
 * - Ad & tracker domain blocker
 * - Media stream sniffer (MP4 / HLS M3U8 / MPD / Audio)
 * - Reader Mode reading-time estimator
 * - HTTPS-Only URL upgrader
 * - Duplicate tab detector
 */
object ErmisPowerTools {

    private val TRACKER_HOSTS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "google-analytics.com",
        "googletagmanager.com",
        "adservice.google.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "hotjar.com",
        "scorecardresearch.com",
        "ads.yahoo.com",
        "amazon-adsystem.com",
    )

    fun isBlockedTrackerUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        val host = lower.substringAfter("://", "").substringBefore('/').substringBefore(':')
        if (host.isBlank()) return false
        return TRACKER_HOSTS.any { blocked -> host == blocked || host.endsWith(".$blocked") } ||
            lower.contains("connect.facebook.net/") && lower.contains("fbevents")
    }

    fun detectSniffedMedia(url: String): SniffedMedia? {
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when {
            path.endsWith(".m3u8") || path.endsWith(".mpd") -> SniffedMedia(url, SniffedMediaKind.HlsStream)
            path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".mkv") -> SniffedMedia(url, SniffedMediaKind.Video)
            path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".opus") -> SniffedMedia(url, SniffedMediaKind.Audio)
            else -> null
        }
    }

    fun estimateReadingMinutes(wordCount: Int): Int =
        if (wordCount <= 0) 0 else ((wordCount + 199) / 200).coerceAtLeast(1)

    fun upgradeToHttps(url: String): String {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true)) return trimmed
        val host = trimmed.substringAfter("://").substringBefore('/').substringBefore(':').lowercase(Locale.ROOT)
        if (host == "localhost" || host == "127.0.0.1" || host.startsWith("192.168.") || host.startsWith("10.")) {
            return trimmed
        }
        return "https://" + trimmed.substring(7)
    }

    /** Returns IDs of duplicate tabs (keeping the first tab per normalized URL). */
    fun findDuplicateTabIds(tabs: List<Pair<String, String>>): Set<String> {
        val seen = HashSet<String>()
        val duplicates = LinkedHashSet<String>()
        for ((id, rawUrl) in tabs) {
            val normalized = rawUrl.trim().trimEnd('/').lowercase(Locale.ROOT)
            if (!seen.add(normalized)) duplicates.add(id)
        }
        return duplicates
    }
}
