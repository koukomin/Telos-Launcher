package de.mm20.launcher2.network.nextdns

import java.net.URI
import java.util.Locale

/** Pure helpers for extracting NextDNS API keys and Profile IDs from my.nextdns.io pages/URLs. */
object NextDnsAutoExtractor {
    private val apiKeyRegex = Regex("""\b([0-9a-fA-F]{40})\b""")
    private val profileIdRegex = Regex("""^[0-9a-fA-F]{6}$""")
    private val reservedPaths = setOf("account", "login", "signup", "reset", "privacy", "terms")

    fun extractApiKey(text: String?): String? {
        if (text.isNullOrBlank()) return null
        return apiKeyRegex.find(text)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
    }

    fun extractProfileIdFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host != "my.nextdns.io") return null
        val firstSegment = uri.path?.trim('/')?.substringBefore('/')?.lowercase(Locale.ROOT) ?: return null
        if (firstSegment in reservedPaths) return null
        return firstSegment.takeIf { profileIdRegex.matches(it) }
    }

    fun isAllowedNextDnsHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return scheme == "https" && (host == "my.nextdns.io" || host.endsWith(".nextdns.io"))
    }
}
