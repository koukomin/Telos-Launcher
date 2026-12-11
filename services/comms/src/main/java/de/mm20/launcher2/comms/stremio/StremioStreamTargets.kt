package de.mm20.launcher2.comms.stremio

/** http(s) or magnet targets for Open with / Telos Downloads. Does not start a second torrent engine. */
object StremioStreamTargets {
    private val videoExtensions = setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "m3u8", "mpd", "ts")

    fun httpUrl(value: String?): String? =
        value?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }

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
