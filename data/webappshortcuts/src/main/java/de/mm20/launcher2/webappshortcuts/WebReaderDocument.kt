package de.mm20.launcher2.webappshortcuts

import org.jsoup.Jsoup

data class WebReaderReference(val href: String, val title: String)

data class WebReaderDocument(val text: String, val links: List<WebReaderReference>)

/** Parses only downloaded bytes; URLs are left untrusted for the reader's origin check. */
fun parseWebReaderDocument(html: String): WebReaderDocument {
    val body = Jsoup.parse(html).body()
    body.select("script,style,iframe,form,object,embed,svg,template").remove()
    val text = body.wholeText().lineSequence().map { it.trim() }.filter { it.isNotBlank() }
        .joinToString("\n").take(100_000)
    val links = body.select("a[href]:not([download])").asSequence()
        .take(500)
        .map { WebReaderReference(it.attr("href"), it.text().ifBlank { it.attr("aria-label") }.take(240)) }
        .toList()
    return WebReaderDocument(text, links)
}
