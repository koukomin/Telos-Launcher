package de.mm20.launcher2.comms.tv

import kotlin.collections.listOf

object TvIds {
    const val CUSTOM_PREFIX = "custom:"
    fun isCustom(id: String): Boolean = (id as java.lang.String).startsWith(CUSTOM_PREFIX)
}

enum class TvPlayerError { NONE, GENERIC, NETWORK, NO_STREAM, NO_STREAMS, ALL_STREAMS_FAILED }

/** One way to receive a channel. [quality] is the label of the catalog ("1080p", "480i", or empty). */
data class TvStream(
    val url: String,
    val quality: String = "",
    val userAgent: String = "",
    val referrer: String = "",
    val title: String = "",
    /** Label of the optional extra source this stream comes from ("Free-TV", "greektvm3u"); empty for the iptv-org catalog */
    val source: String = "",
)

/**
 * A channel of the catalog or a custom channel of the user (then [isCustom] is true and the id starts
 * with [TvIds.CUSTOM_PREFIX]). [streams] are in the order they are tried: best quality first.
 * [country] is an upper case ISO 3166 code ("GB" also for the catalog's "UK"), or empty.
 * [languages] are lower case ISO 639-3 codes ("ell"), [categories] are catalog category ids ("news").
 */
data class TvChannel(
    val id: String,
    val name: String,
    val altNames: List<String> = emptyList(),
    val country: String = "",
    val languages: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val logoUrl: String = "",
    val streams: List<TvStream> = emptyList(),
    val isCustom: Boolean = false,
    /** Only for custom channels: the group-title of the playlist or the group the user typed */
    val group: String = "",
    /** True for channels that exist only in the optional extra Greek playlists (see [TvExtraSources]); the UI may mark them */
    val isExtra: Boolean = false,
) {
    val displayLogoUrl: String
        get() = if (logoUrl.length > 0) logoUrl else if (id.length > 0) "https://iptv-org.github.io/iptv/logos/${id}.png" else ""
}

data class TvCountry(val code: String, val name: String, val flag: String, val channelCount: Int)
data class TvCategory(val id: String, val name: String, val flag: String = "", val channelCount: Int = 0)
data class TvLanguage(val code: String, val name: String, val flag: String = "", val channelCount: Int = 0)

data class TvCustomChannel(
    val id: String = "",
    val name: String,
    val streamUrl: String = "",
    val logoUrl: String = "",
    val group: String = "",
    val addedAt: Long = 0L,
) {
    fun toChannel(): TvChannel = TvChannel(
        id = id,
        name = name,
        logoUrl = logoUrl,
        streams = if (streamUrl.length > 0) listOf(TvStream(url = streamUrl)) else emptyList(),
        isCustom = true,
        group = group,
    )
}

data class TvRecent(val channelId: String, val lastPlayedTime: Long = 0L)

data class TvSaveResult(val success: Boolean, val error: String? = null) {
    companion object {
        val SAVED = TvSaveResult(true)
        val INVALID_NAME = TvSaveResult(false, "INVALID_NAME")
        val INVALID_URL = TvSaveResult(false, "INVALID_URL")
        val INVALID_STREAM_URL = TvSaveResult(false, "INVALID_STREAM_URL")
        val INVALID_LOGO_URL = TvSaveResult(false, "INVALID_LOGO_URL")
        val ALREADY_EXISTS = TvSaveResult(false, "ALREADY_EXISTS")
        val DUPLICATE_URL = TvSaveResult(false, "DUPLICATE_URL")
        val LIMIT_REACHED = TvSaveResult(false, "LIMIT_REACHED")
    }
}

data class TvImportResult(val added: Int = 0, val total: Int = 0, val skipped: Int = 0, val truncated: Boolean = false, val tooLarge: Boolean = false, val error: String? = null)

data class TvRefreshStatus(
    val refreshing: Boolean = false,
    val lastCheckedAt: Long = 0L,
    val lastChangedAt: Long = 0L,
    val failed: Boolean = false,
    val failureDetail: String? = null,
    val error: String? = null,
)
