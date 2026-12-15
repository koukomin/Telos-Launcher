package de.mm20.launcher2.weather

import de.mm20.launcher2.serialization.Json
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URI
import kotlin.math.roundToInt

data class WeatherLocationPhoto(
    val title: String,
    val thumbnailUrl: String,
    val sourceUrl: String,
    val artist: String,
    val license: String,
)

private val commonsClient by lazy {
    HttpClient {
        expectSuccess = true
        install(HttpTimeout) { requestTimeoutMillis = 12_000 }
        install(ContentNegotiation) { json(Json.Lenient) }
    }
}

/** Wikimedia Commons photos near a forecast location. No photo or exact position is uploaded. */
suspend fun loadWeatherLocationPhotos(latitude: Double, longitude: Double): List<WeatherLocationPhoto> {
    require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    fun round(value: Double) = (value * 100).roundToInt() / 100.0
    return commonsClient.get("https://commons.wikimedia.org/w/api.php") {
        header("User-Agent", "Telos-Launcher (https://github.com/koukomin/Telos-Launcher)")
        parameter("action", "query")
        parameter("format", "json")
        parameter("formatversion", 2)
        parameter("generator", "geosearch")
        parameter("ggsprimary", "all")
        parameter("ggsnamespace", 6)
        parameter("ggscoord", "${round(latitude)}|${round(longitude)}")
        parameter("ggsradius", 5000)
        parameter("ggslimit", 20)
        parameter("prop", "imageinfo")
        parameter("iiprop", "url|mime|extmetadata")
        parameter("iiextmetadatafilter", "Artist|Attribution|LicenseShortName")
        parameter("iiurlwidth", 640)
    }.body<CommonsResponse>().photos()
}

@Serializable
internal data class CommonsResponse(val query: CommonsQuery? = null, val error: CommonsError? = null) {
    fun photos(): List<WeatherLocationPhoto> {
        check(error == null) { "Wikimedia Commons returned an error" }
        return query?.pages.orEmpty().mapNotNull { page ->
            val image = page.imageinfo.firstOrNull() ?: return@mapNotNull null
            val thumbnail = image.thumburl?.takeIf { isHttpsHost(it, "upload.wikimedia.org", "thumb.wikimedia.org") }
                ?: return@mapNotNull null
            val source = image.descriptionurl?.takeIf { isHttpsHost(it, "commons.wikimedia.org") }
                ?: return@mapNotNull null
            if (image.mime !in setOf("image/jpeg", "image/png", "image/webp")) return@mapNotNull null
            val license = image.metadata["LicenseShortName"]?.value ?: return@mapNotNull null
            val publicDomain = license == "CC0" || license == "Public domain"
            if (!publicDomain && !COMMONS_LICENSE.matches(license)) return@mapNotNull null
            val artist = image.metadata["Attribution"]?.value?.takeIf { it.isNotBlank() }
                ?: image.metadata["Artist"]?.value.orEmpty()
            if (!publicDomain && artist.isBlank()) return@mapNotNull null
            WeatherLocationPhoto(page.title.removePrefix("File:").take(200), thumbnail, source, artist.take(2000), license)
        }.distinctBy { it.sourceUrl }.take(12)
    }
}

@Serializable internal data class CommonsQuery(val pages: List<CommonsPage> = emptyList())
@Serializable internal data class CommonsError(val code: String)
@Serializable internal data class CommonsPage(val title: String, val imageinfo: List<CommonsImage> = emptyList())
@Serializable internal data class CommonsImage(
    val thumburl: String? = null,
    val descriptionurl: String? = null,
    val mime: String? = null,
    @SerialName("extmetadata") val metadata: Map<String, CommonsMetadata> = emptyMap(),
)
@Serializable internal data class CommonsMetadata(val value: String)

private val COMMONS_LICENSE = Regex("""CC BY(?:-SA)? [0-9]+\.[0-9]+(?: [A-Z]{2})?""")

private fun isHttpsHost(url: String, vararg hosts: String): Boolean = runCatching {
    val uri = URI(url)
    uri.scheme == "https" && uri.host in hosts && uri.rawUserInfo == null && uri.port in listOf(-1, 443)
}.getOrDefault(false)
