package de.mm20.launcher2.comms.stremio

/** http(s) or magnet targets for Open with / Telos Downloads. Does not start a second torrent engine. */
object StremioStreamTargets {
    private val videoExtensions = setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "m3u8", "mpd", "ts")
    private val infoHash = Regex("^[0-9a-fA-F]{40}$|^[A-Za-z2-7]{32}$")
    private val magnetHash = Regex("xt=urn:btih:([0-9a-fA-F]{40}|[A-Za-z2-7]{32})", RegexOption.IGNORE_CASE)
    private val youtubeId = Regex("^[A-Za-z0-9_-]{11}$")
    private val youtubeEmbed = Regex("/(?:embed|shorts)/([A-Za-z0-9_-]{11})")

    fun httpUrl(value: String?): String? =
        value?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }

    /** HTTP(S) the in-app player can open, including LAN and loopback streaming servers. */
    fun playbackHttpUrl(value: String?): String? {
        val url = httpUrl(value) ?: return null
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        return url.takeIf { uri.userInfo == null && !uri.host.isNullOrBlank() }
    }

    fun magnetInfoHash(value: String?): String? {
        val text = value?.trim().orEmpty()
        if (infoHash.matches(text)) return text
        if (!text.startsWith("magnet:", true)) return null
        return magnetHash.find(text)?.groupValues?.get(1)
    }

    fun youtubeVideoId(value: String?): String? {
        val text = value?.trim().orEmpty()
        if (youtubeId.matches(text)) return text
        val uri = runCatching { java.net.URI(text) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(java.util.Locale.ROOT) ?: return null
        if (host == "youtu.be") return uri.path.trim('/').substringBefore('?').takeIf { youtubeId.matches(it) }
        if (!host.endsWith("youtube.com") && !host.endsWith("youtube-nocookie.com")) return null
        val v = uri.query?.split('&').orEmpty().firstNotNullOfOrNull { part ->
            val pair = part.split('=', limit = 2)
            pair.getOrNull(1)?.takeIf { pair.getOrNull(0) == "v" }
        }
        if (v != null && youtubeId.matches(v)) return v
        return youtubeEmbed.find(uri.path.orEmpty())?.groupValues?.get(1)
    }

    /** A provider's webpage is not a video source unless it has a direct media path. */
    fun playerUrl(direct: String?, external: String? = null): String? {
        fun publicUrl(value: String?): String? = httpUrl(value)?.takeIf {
            val uri = runCatching { java.net.URI(it) }.getOrNull()
            uri?.userInfo == null && de.mm20.launcher2.comms.media.video.Http.isPublicWeb(it)
        }
        return publicUrl(direct) ?: publicUrl(external)?.takeIf {
            runCatching {
                val path = java.net.URI(it).path.orEmpty()
                path.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in videoExtensions
            }.getOrDefault(false)
        }
    }

    fun userAgent(value: String?): String? = value?.trim()?.takeIf { text ->
        text.isNotEmpty() && text.length <= 256 && text.all { it in ' '..'~' }
    }

    /** ACTION_VIEW target: web http(s) URL, or a magnet for torrents. */
    fun externalViewUri(stream: StreamItem, title: String): String? = when (stream.kind) {
        StreamItem.Kind.Web -> stream.playableUrl
        StreamItem.Kind.Torrent -> StremioProtocol.magnet(stream, title)
        else -> null
    }

    /** Telos Downloads extra: http(s) file URL or magnet. */
    fun downloadUrl(stream: StreamItem, title: String): String? = when (stream.kind) {
        StreamItem.Kind.Web -> stream.playableUrl
        StreamItem.Kind.Torrent -> StremioProtocol.magnet(stream, title)
        else -> null
    }
}
