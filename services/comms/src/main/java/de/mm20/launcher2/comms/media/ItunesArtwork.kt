package de.mm20.launcher2.comms.media

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Cover and poster lookup through the public iTunes Search API. No API key. */
object ItunesArtwork {
    data class Hit(
        val artworkUrl: String,
        val year: String = "",
        val title: String = "",
    )

    fun song(artist: String, title: String): Hit? =
        search("$artist $title", "song")

    fun movie(title: String, year: Int?): Hit? =
        search(listOfNotNull(title, year?.toString()).joinToString(" "), "movie")
            ?: search(title, "movie")

    fun series(title: String, year: Int?): Hit? =
        search(listOfNotNull(title, year?.toString()).joinToString(" "), "tvSeason")
            ?: search(title, "tvSeason")

    private fun search(term: String, entity: String): Hit? {
        val q = term.trim()
        if (q.isBlank()) return null
        return runCatching {
            val url = "https://itunes.apple.com/search?media=all&limit=1&entity=" +
                URLEncoder.encode(entity, "UTF-8") +
                "&term=" + URLEncoder.encode(q, "UTF-8")
            val body = get(url)
            val item = JSONObject(body).optJSONArray("results")?.optJSONObject(0) ?: return null
            val art = item.optString("artworkUrl100").ifBlank { item.optString("artworkUrl60") }
            if (art.isBlank()) return null
            val large = art
                .replace("100x100bb", "600x600bb")
                .replace("60x60bb", "600x600bb")
            val date = item.optString("releaseDate").ifBlank { item.optString("releaseDate") }
            Hit(
                artworkUrl = large,
                year = date.take(4),
                title = item.optString("trackName").ifBlank { item.optString("collectionName") },
            )
        }.getOrNull()
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "Telos/1.0 (https://github.com/koukomin/Telos-Launcher)")
        try {
            check(c.responseCode in 200..299) { "iTunes HTTP ${c.responseCode}" }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
