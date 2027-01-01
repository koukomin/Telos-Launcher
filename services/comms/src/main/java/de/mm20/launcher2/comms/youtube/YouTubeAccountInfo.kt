package de.mm20.launcher2.comms.youtube

import org.json.JSONArray
import org.json.JSONObject

/**
 * Public identity of the signed-in YouTube / YouTube Music account.
 * Never holds cookies or tokens; safe to cache and to show in the UI.
 * For a brand account this is the selected channel identity, which is
 * exactly what the account menu header reports.
 */
data class YouTubeAccountInfo(
    val name: String,
    val handle: String?,
    val email: String?,
    val avatarUrl: String?,
) {
    /** One or two letters for the fallback avatar when no photo loads. */
    val initials: String
        get() = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .take(2).joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "?" }
}

/**
 * Parses the Innertube `account/account_menu` response. The header renderer
 * is searched recursively because its exact nesting differs between the
 * WEB (youtube.com) and WEB_REMIX (music.youtube.com) clients.
 */
internal object YouTubeAccountInfoParser {
    fun parse(body: String): YouTubeAccountInfo? = runCatching {
        val header = findHeader(JSONObject(body), depth = 0) ?: return null
        val name = text(header.optJSONObject("accountName"))?.takeIf { it.isNotBlank() } ?: return null
        YouTubeAccountInfo(
            name = name,
            handle = text(header.optJSONObject("channelHandle"))?.takeIf { it.isNotBlank() },
            email = text(header.optJSONObject("email"))?.takeIf { it.isNotBlank() },
            avatarUrl = avatarUrl(header.optJSONObject("accountPhoto")),
        )
    }.getOrNull()

    private fun findHeader(node: Any?, depth: Int): JSONObject? {
        if (depth > 24) return null
        return when (node) {
            is JSONObject -> node.optJSONObject("activeAccountHeaderRenderer")
                ?: node.keys().asSequence().firstNotNullOfOrNull { findHeader(node.opt(it), depth + 1) }
            is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { findHeader(node.opt(it), depth + 1) }
            else -> null
        }
    }

    private fun text(node: JSONObject?): String? {
        if (node == null) return null
        node.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = node.optJSONArray("runs") ?: return null
        return buildString {
            for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }.takeIf { it.isNotBlank() }
    }

    private fun avatarUrl(photo: JSONObject?): String? {
        val thumbnails = photo?.optJSONArray("thumbnails") ?: return null
        var best: String? = null
        var bestWidth = -1
        for (i in 0 until thumbnails.length()) {
            val thumb = thumbnails.optJSONObject(i) ?: continue
            val url = thumb.optString("url").takeIf { it.isNotBlank() } ?: continue
            val width = thumb.optInt("width", 0)
            if (width >= bestWidth) { bestWidth = width; best = url }
        }
        return best?.let(::upgradeAvatarUrl)
    }

    /** Google avatar URLs accept a size suffix; ask for a crisp 176px crop. */
    internal fun upgradeAvatarUrl(url: String): String {
        val https = when {
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") -> "https://" + url.removePrefix("http://")
            else -> url
        }
        return https.replace(Regex("=s\\d+(-[^/?#]*)?$"), "=s176-c-k-c0x00ffffff-no-rj")
    }
}
