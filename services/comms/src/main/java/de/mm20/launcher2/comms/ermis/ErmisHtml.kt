package de.mm20.launcher2.comms.ermis

import java.net.URI
import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.safety.Safelist

/** Only passive formatting survives. The UI renderer independently refuses every network request. */
internal object ErmisHtml {
    const val MAX_HTML = 200_000
    private const val MAX_LINK = 2_048
    // A domain-looking token in anchor text, e.g. "www.example.org" or "https://example.org/x".
    private val domainInText = Regex("""(?i)\b(?:https?://)?((?:[a-z0-9-]+\.)+[a-z]{2,})(?::\d+)?(?:/\S*)?""")

    fun sanitize(source: String): String {
        if (source.length > MAX_HTML) return ""
        val safe = Safelist.relaxed()
            .removeTags("img")
            .addAttributes("table", "width", "cellpadding", "cellspacing", "border")
            .addAttributes("td", "colspan", "rowspan", "align")
            .addAttributes("th", "colspan", "rowspan", "align")
            .addAttributes(":all", "dir")
            .removeProtocols("a", "href", "ftp", "mailto")
        val clean = Jsoup.clean(source, "", safe, org.jsoup.nodes.Document.OutputSettings().prettyPrint(false))
        val hardened = hardenLinks(clean)
        return hardened.takeIf { it.length <= MAX_HTML }.orEmpty()
    }

    /**
     * Phishing hardening on the surviving http(s) links:
     * - a href carrying userinfo ("https://trusted.example@evil.example/") loses its href:
     *   the visible authority is a lie and no legitimate mail link needs embedded credentials;
     * - an over-long href (the UI would refuse it anyway) loses its href instead of looking tappable;
     * - anchor text that names a different domain than the href host gets the real host appended,
     *   so "example.org" pointing elsewhere reads as "example.org (evil.example)".
     */
    private fun hardenLinks(clean: String): String {
        if (!clean.contains("<a", ignoreCase = true)) return clean
        val doc = Jsoup.parseBodyFragment(clean)
        doc.outputSettings().prettyPrint(false)
        for (anchor in doc.select("a[href]")) {
            val href = anchor.attr("href").trim()
            val uri = runCatching { URI(href) }.getOrNull()
            val host = uri?.host?.lowercase(Locale.ROOT)?.removePrefix("www.")
            if (href.length > MAX_LINK || uri == null || uri.userInfo != null) {
                anchor.removeAttr("href")
                continue
            }
            // A non-ASCII (IDN) host parses to null here; keep the link, skip the annotation.
            if (host.isNullOrBlank()) continue
            val claimed = domainInText.find(anchor.text())?.groupValues?.get(1)
                ?.lowercase(Locale.ROOT)?.removePrefix("www.")
            if (claimed != null && claimed != host && !host.endsWith(".$claimed")) {
                anchor.appendText(" ($host)")
            }
        }
        return doc.body().html()
    }
}
