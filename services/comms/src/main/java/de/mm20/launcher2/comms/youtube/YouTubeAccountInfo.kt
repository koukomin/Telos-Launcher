package de.mm20.launcher2.comms.youtube

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

/**
 * Identity of the signed-in YouTube / YouTube Music account.
 * Never holds cookies or tokens. Email is only for the current UI session,
 * not persisted as public profile information.
 * For a brand account this is the selected channel identity, which is
 * exactly what the account menu header reports.
 */
data class YouTubeAccountInfo(
    val name: String,
    val handle: String?,
    val email: String?,
    val avatarUrl: String?,
) {
    /** UI callers also validate any object they receive, including cached identities. */
    val safeAvatarUrl: String? get() = avatarUrl?.let(YouTubeAccountInfoParser::upgradeAvatarUrl)

    /** One or two letters for the fallback avatar when no photo loads. */
    val initials: String
        get() = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .take(2).joinToString("") { word ->
                String(Character.toChars(Character.toUpperCase(word.codePointAt(0))))
            }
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
            val url = upgradeAvatarUrl(thumb.optString("url")) ?: continue
            val width = thumb.optInt("width", 0)
            if (width >= bestWidth) { bestWidth = width; best = url }
        }
        return best
    }

    // Only the known Google/YouTube profile image CDNs, not arbitrary URLs
    // supplied by the account menu (including local/file/content schemes).
    private val avatarHosts = setOf("yt3.ggpht.com", "yt3.googleusercontent.com",
        "lh3.googleusercontent.com", "lh4.googleusercontent.com",
        "lh5.googleusercontent.com", "lh6.googleusercontent.com")

    /** Validate before choosing a thumbnail; enlarge Google's size suffix. */
    internal fun upgradeAvatarUrl(url: String): String? {
        val value = url.trim()
        if (value.isEmpty() || value.length > 4096) return null
        val input = when {
            value.startsWith("//") -> "https:$value"
            else -> value
        }
        val uri = runCatching { URI(input) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (!uri.scheme.equals("https", true) || host !in avatarHosts ||
            uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443) ||
            uri.rawPath.isNullOrBlank() || uri.rawFragment != null) return null
        // Keep encoded paths/queries intact; credentials aren't attached to this URL.
        return input.replace(Regex("=s\\d+(-[^/?#]*)?$"), "=s176-c-k-c0x00ffffff-no-rj")
    }
}
