package de.mm20.launcher2.comms.ermis

import java.net.URI
import java.util.Locale
import org.jsoup.Jsoup

data class ErmisMailLink(val label: String, val url: String)

/** Shared, fail-closed policy for sanitized email anchors and explicit external-link review. */
object ErmisMailLinks {
    private const val MAX_LINK = 2_048

    fun validatedUrl(raw: String?): String? {
        val href = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_LINK } ?: return null
        if (href.any { it.isISOControl() || it.isWhitespace() ||
                    it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' || it == '\\' }) return null
        return runCatching {
            val parsed = URI(href).parseServerAuthority()
            val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
            val host = parsed.host?.lowercase(Locale.ROOT) ?: return null
            if (scheme !in setOf("https", "http") || parsed.isOpaque || parsed.rawUserInfo != null ||
                host.isBlank() || parsed.port !in -1..65535 || parsed.port == 0) return null
            // Browsers interpret legacy numeric hosts as IPv4, sometimes using octal/hex.
            // Avoid displaying an authority that the eventual browser will reinterpret.
            val lastLabel = host.removeSuffix(".").substringAfterLast('.')
            if (!host.startsWith("[") && (lastLabel.all(Char::isDigit) ||
                    lastLabel.matches(Regex("(?i)0x[0-9a-f]+")))) {
                val octets = host.split('.')
                if (octets.size != 4 || octets.any { octet ->
                        octet.isEmpty() || (octet.length > 1 && octet.startsWith('0')) ||
                            octet.toIntOrNull()?.let { it !in 0..255 } != false
                    }) return null
            }
            // Render the actual ASCII authority (including IDN punycode) and encoded path.
            // Ambiguous authorities that Java cannot parse are refused, not guessed.
            val uri = URI(parsed.toASCIIString()).normalize()
            val defaultPort = if (scheme == "https") 443 else 80
            buildString {
                append(scheme).append("://").append(host)
                if (parsed.port >= 0 && parsed.port != defaultPort) append(':').append(parsed.port)
                append(uri.rawPath.orEmpty().ifEmpty { "/" })
                uri.rawQuery?.let { append('?').append(it) }
                uri.rawFragment?.let { append('#').append(it) }
            }.takeIf { it.length <= MAX_LINK }
        }.getOrNull()
    }

    /** Reuse the same sanitizer at the rendering boundary; no raw mail is sent to WebView. */
    fun safeDocument(html: String): String = ErmisHtml.sanitize(html)

    fun links(safeHtml: String): List<ErmisMailLink> {
        if (safeHtml.length > ErmisHtml.MAX_HTML) return emptyList()
        return Jsoup.parseBodyFragment(safeHtml).select("a[href]").mapNotNull { anchor ->
            val url = validatedUrl(anchor.attr("href")) ?: return@mapNotNull null
            ErmisMailLink(anchor.text().ifBlank { url }, url)
        }.distinctBy { it.url }
    }

    /** Navigation from WebView alone is never sufficient; it must be a user-initiated main-frame anchor. */
    fun reviewedGestureUrl(raw: String?, isMainFrame: Boolean, hasGesture: Boolean, documentLinks: Set<String>): String? {
        if (!isMainFrame || !hasGesture) return null
        return validatedUrl(raw)?.takeIf { it in documentLinks }
    }
}
