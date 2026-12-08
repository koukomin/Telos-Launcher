package de.mm20.launcher2.comms.media.video

import android.content.Context
import android.net.Uri
import de.mm20.launcher2.comms.media.ItunesArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

/** Poster and description of a movie or a series, from The Movie Database. */
data class VideoMeta(
    val tmdbId: Long,
    val isSeries: Boolean,
    val title: String,
    val overview: String,
    val posterUrl: String?,
    val year: String,
    val rating: Double,
)

/**
 * Looks up posters and descriptions at TMDB (https://www.themoviedb.org) with the user's own API key
 * and keeps the answers on the device, so every title is asked for only once.
 * This product uses the TMDB API but is not endorsed or certified by TMDB.
 */
object VideoMetadata {

    private val memory = HashMap<String, VideoMeta?>()

    private fun cacheFile(context: Context) = File(context.filesDir, "video_metadata.json")

    /** Answers from TMDB and from Wikipedia are kept apart, so adding a TMDB key later gets real posters */
    private fun key(series: Boolean, title: String, year: Int?, tmdb: Boolean) =
        (if (tmdb) "tmdb:" else "wiki:") + (if (series) "tv:" else "movie:") + title.lowercase().trim() + (year?.let { ":$it" } ?: "")

    @Synchronized
    private fun loadDisk(context: Context): JSONObject =
        runCatching { JSONObject(cacheFile(context).readText()) }.getOrDefault(JSONObject())

    @Synchronized
    private fun saveDisk(context: Context, k: String, meta: VideoMeta?) {
        val all = loadDisk(context)
        all.put(
            k,
            if (meta == null) JSONObject().put("none", System.currentTimeMillis())
            else JSONObject()
                .put("id", meta.tmdbId).put("series", meta.isSeries).put("title", meta.title)
                .put("overview", meta.overview).put("poster", meta.posterUrl ?: "")
                .put("year", meta.year).put("rating", meta.rating)
        )
        runCatching { cacheFile(context).writeText(all.toString()) }
    }

    private fun fromJson(o: JSONObject) = VideoMeta(
        tmdbId = o.optLong("id"),
        isSeries = o.optBoolean("series"),
        title = o.optString("title"),
        overview = o.optString("overview"),
        posterUrl = o.optString("poster").ifBlank { null },
        year = o.optString("year"),
        rating = o.optDouble("rating", 0.0),
    )

    /** Cached answer, or null when nothing is known (yet) */
    @Synchronized
    fun cached(context: Context, series: Boolean, title: String, year: Int?, tmdb: Boolean): VideoMeta? {
        val k = key(series, title, year, tmdb)
        if (memory.containsKey(k)) return memory[k]
        val o = loadDisk(context).optJSONObject(k) ?: return null
        if (o.has("none")) {
            val age = System.currentTimeMillis() - o.optLong("none")
            if (age in 0 until 3_600_000L) {
                memory[k] = null
                return null
            }
            return null
        }
        val meta = fromJson(o)
        memory[k] = meta
        return meta
    }

    /** True when a poster is already cached for this title. */
    @Synchronized
    fun known(context: Context, series: Boolean, title: String, year: Int?, tmdb: Boolean): Boolean {
        return cached(context, series, title, year, tmdb)?.posterUrl != null
    }

    internal fun sanitizeTitle(raw: String): String {
        return raw.replace(Regex("(?i)\\b(1080p|720p|480p|2160p|4k|webrip|web-dl|bluray|bdrip|hdrip|x264|x265|hevc|aac|dts|5\\.1|repack|proper|h264|h265)\\b"), " ")
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    suspend fun lookup(
        context: Context,
        apiKey: String,
        series: Boolean,
        title: String,
        year: Int?,
        language: String = "en",
    ): VideoMeta? = withContext(Dispatchers.IO) {
        val cleanTitle = sanitizeTitle(title)
        if (cleanTitle.isBlank()) return@withContext null
        val tmdb = apiKey.isNotBlank()
        if (known(context, series, cleanTitle, year, tmdb)) return@withContext cached(context, series, cleanTitle, year, tmdb)
        val k = key(series, cleanTitle, year, tmdb)
        val noneAge = synchronized(this@VideoMetadata) {
            val stamp = loadDisk(context).optJSONObject(k)?.optLong("none", -1L) ?: -1L
            if (stamp < 0L) -1L else System.currentTimeMillis() - stamp
        }
        if (noneAge in 0 until 10 * 60 * 1000L) return@withContext null
        try {
            if (!tmdb) {
                val meta = if (series) (tvmaze(cleanTitle, year) ?: wikipedia(series, cleanTitle, year) ?: itunesMeta(series, cleanTitle, year))
                           else (wikipedia(series, cleanTitle, year) ?: itunesMeta(series, cleanTitle, year))
                val withArt = if (meta?.posterUrl.isNullOrBlank()) itunesMeta(series, cleanTitle, year, meta) else meta
                val cachedArt = withArt?.copy(
                    posterUrl = withArt.posterUrl?.let { cachePosterImage(context, it) }
                )
                synchronized(this@VideoMetadata) { memory[k] = cachedArt }
                saveDisk(context, k, cachedArt)
                return@withContext cachedArt
            }
            val kind = if (series) "tv" else "movie"
            val yearParam = when {
                year == null -> ""
                series -> "&first_air_date_year=$year"
                else -> "&year=$year"
            }
            val url = "https://api.themoviedb.org/3/search/$kind?api_key=${URLEncoder.encode(apiKey, "UTF-8")}" +
                "&query=${URLEncoder.encode(cleanTitle, "UTF-8")}&language=$language$yearParam"
            val body = get(url)
            val first = JSONObject(body).optJSONArray("results")?.optJSONObject(0)
            val meta = first?.let {
                VideoMeta(
                    tmdbId = it.optLong("id"),
                    isSeries = series,
                    title = it.optString(if (series) "name" else "title"),
                    overview = it.optString("overview"),
                    posterUrl = it.optString("poster_path").takeIf { p -> p.isNotBlank() && p != "null" }
                        ?.let { p -> "https://image.tmdb.org/t/p/w342$p" },
                    year = it.optString(if (series) "first_air_date" else "release_date").take(4),
                    rating = it.optDouble("vote_average", 0.0),
                )
            }
            val withArt = if (meta?.posterUrl.isNullOrBlank()) (if (series) tvmaze(cleanTitle, year) else itunesMeta(series, cleanTitle, year, meta)) else meta
            val cachedArt = withArt?.copy(
                posterUrl = withArt.posterUrl?.let { cachePosterImage(context, it) }
            )
            synchronized(this@VideoMetadata) { memory[k] = cachedArt }
            saveDisk(context, k, cachedArt)
            cachedArt
        } catch (e: Exception) {
            // network trouble: do not remember, try again next time
            null
        }
    }

    fun tvmaze(title: String, year: Int?): VideoMeta? {
        val url = "https://api.tvmaze.com/singlesearch/shows?q=${URLEncoder.encode(title, "UTF-8")}&embed=episodes"
        val response = runCatching { get(url) }.getOrNull() ?: return null
        val show = JSONObject(response)
        val showName = show.optString("name")
        if (showName.isBlank()) return null
        
        val summaryHtml = show.optString("summary")
        val summary = summaryHtml.replace(Regex("<[^>]*>"), "").trim()
        
        val ratingObj = show.optJSONObject("rating")
        val rating = ratingObj?.optDouble("average", 0.0) ?: 0.0
        
        val imageObj = show.optJSONObject("image")
        val posterUrl = imageObj?.optString("original")?.ifBlank { imageObj.optString("medium") }?.ifBlank { null }
        
        val premiered = show.optString("premiered")
        val showYear = premiered.take(4)
        
        return VideoMeta(
            tmdbId = show.optLong("id"),
            isSeries = true,
            title = showName,
            overview = summary,
            posterUrl = posterUrl,
            year = showYear,
            rating = rating,
        )
    }

    fun cachePosterImage(context: Context, urlString: String): String {
        if (urlString.startsWith("file://") || urlString.startsWith("/")) return urlString
        val posterDir = File(context.filesDir, "video_posters")
        if (!posterDir.exists()) posterDir.mkdirs()
        
        val md = MessageDigest.getInstance("SHA-256")
        val hash = md.digest(urlString.toByteArray())
            .joinToString("") { java.lang.String.format(Locale.US, "%02x", it) }
        val localFile = File(posterDir, "$hash.jpg")
        if (localFile.exists() && localFile.length() > 0) {
            return Uri.fromFile(localFile).toString()
        }
        
        runCatching {
            val connection = URL(urlString).openConnection() as HttpURLConnection
            connection.connectTimeout = 8000
            connection.readTimeout = 10000
            connection.connect()
            if (connection.responseCode == 200) {
                connection.inputStream.use { input ->
                    FileOutputStream(localFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
        
        return if (localFile.exists() && localFile.length() > 0) Uri.fromFile(localFile).toString() else urlString
    }

    /**
     * Without a TMDB key the lead image and the first paragraph of the Wikipedia article are used:
     * no account is needed. The article is only taken when its title contains the searched title.
     */
    private fun itunesMeta(series: Boolean, title: String, year: Int?, base: VideoMeta? = null): VideoMeta? {
        val hit = if (series) ItunesArtwork.series(title, year) else ItunesArtwork.movie(title, year)
        if (hit == null) return base
        return (base ?: VideoMeta(0, series, title, "", null, year?.toString().orEmpty(), 0.0)).copy(
            posterUrl = hit.artworkUrl,
            year = base?.year?.ifBlank { hit.year } ?: hit.year,
        )
    }

    private fun wikipedia(series: Boolean, title: String, year: Int?): VideoMeta? {
        val search = when {
            series -> "$title television series"
            year != null -> "$title $year film"
            else -> "$title film"
        }
        val url = "https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search" +
            "&gsrlimit=3&gsrsearch=${URLEncoder.encode(search, "UTF-8")}&prop=pageimages%7Cextracts" +
            "&piprop=thumbnail&pithumbsize=342&exintro=1&explaintext=1&exsentences=3&exlimit=3"
        val pages = JSONObject(get(url)).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val wanted = title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        val candidates = pages.keys().asSequence().map { pages.getJSONObject(it) }
            .sortedBy { it.optInt("index", 99) }
            .filter { page ->
                page.optString("title").lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").contains(wanted)
            }
            .toList()
        val page = candidates.firstOrNull { it.has("thumbnail") } ?: candidates.firstOrNull() ?: return null
        return VideoMeta(
            tmdbId = 0,
            isSeries = series,
            title = page.optString("title").substringBefore(" ("),
            overview = page.optString("extract"),
            posterUrl = page.optJSONObject("thumbnail")?.optString("source")?.ifBlank { null },
            year = year?.toString().orEmpty(),
            rating = 0.0,
        )
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "Telos Video/1.0 (https://github.com/koukomin/Telos-Launcher)")
        try {
            if (c.responseCode !in 200..299) error("TMDB answered ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
