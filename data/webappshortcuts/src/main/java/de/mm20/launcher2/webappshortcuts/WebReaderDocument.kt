package de.mm20.launcher2.webappshortcuts

import org.jsoup.Jsoup

/** Parses only downloaded bytes, with no resource fetches, clickable intents or active content. */
fun webReaderText(html: String): String {
    val body = Jsoup.parse(html).body()
    body.select("script,style,iframe,form,object,embed,svg,template").remove()
    return body.wholeText().lineSequence().map { it.trim() }.filter { it.isNotBlank() }
        .joinToString("\n").take(100_000)
}
