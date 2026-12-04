package de.mm20.launcher2.appmanagement

import java.net.URI

/**
 * URL Tracking Parameter Sanitizer for Telos Launcher.
 * Strips tracking and analytics parameters (utm_*, fbclid, gclid, si, igshid, etc.)
 * from URLs to preserve user privacy when copying or sharing links.
 */
object TelosUrlSanitizer {

    private val trackingParams = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "fbclid", "gclid", "dclid", "msclkid", "si", "igshid", "mc_eid",
        "ref", "ref_src", "ref_url", "_hsenc", "_hsmi", "feature"
    )

    /**
     * Sanitizes a given URL string by stripping known tracking query parameters.
     */
    fun sanitizeUrl(urlStr: String): String {
        if (urlStr.isBlank()) return urlStr

        return try {
            val uri = URI(urlStr)
            val query = uri.rawQuery ?: return urlStr
            if (query.isBlank()) return urlStr

            val pairs = java.lang.String(query).split("&")
            val cleanPairs = java.util.ArrayList<String>()
            var modified = false

            for (p in pairs) {
                val pair = p as java.lang.String
                val idx = pair.indexOf("=")
                val key = if (idx > 0) pair.substring(0, idx) else pair.toString()
                val lowerKey = java.lang.String(key).toLowerCase(java.util.Locale.ROOT) as java.lang.String
                if (trackingParams.contains(lowerKey.toString()) || lowerKey.startsWith("utm_")) {
                    modified = true
                } else {
                    cleanPairs.add(pair.toString())
                }
            }

            if (!modified) return urlStr

            val newQuery = if (!cleanPairs.isEmpty()) java.lang.String.join("&", cleanPairs) else null
            URI(uri.scheme, uri.authority, uri.path, newQuery, uri.fragment).toString()
        } catch (e: Exception) {
            urlStr
        }
    }
}
