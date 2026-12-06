package de.mm20.launcher2.appmanagement

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** Removes tracking parameters without changing the encoding of the remaining URL. */
object TelosUrlSanitizer {
    private val trackingParams = setOf(
        "fbclid", "gclid", "dclid", "msclkid", "si", "igshid", "mc_eid",
        "ref", "ref_src", "ref_url", "_hsenc", "_hsmi", "feature",
    )

    fun sanitizeUrl(urlStr: String): String {
        val uri = runCatching { URI(urlStr) }.getOrNull() ?: return urlStr
        val query = uri.rawQuery ?: return urlStr
        val pairs = query.split('&')
        val clean = pairs.filterNot {
            val key = URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8.name()).lowercase(Locale.ROOT)
            key.startsWith("utm_") || key in trackingParams
        }
        if (clean.size == pairs.size) return urlStr
        val beforeFragment = urlStr.substringBefore('#')
        return buildString {
            append(beforeFragment.substringBefore('?'))
            if (clean.isNotEmpty()) append('?').append(clean.joinToString("&"))
            uri.rawFragment?.let { append('#').append(it) }
        }
    }

    /** Reject opaque, credential-bearing and non-web URLs before creating a browsable intent. */
    fun webUrl(value: String): String? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", true) && !uri.scheme.equals("http", true)) return null
        if (uri.host.isNullOrEmpty() || uri.rawUserInfo != null) return null
        val clean = sanitizeUrl(value)
        return uri.scheme.lowercase(Locale.ROOT) + clean.substring(uri.scheme.length)
    }
}
