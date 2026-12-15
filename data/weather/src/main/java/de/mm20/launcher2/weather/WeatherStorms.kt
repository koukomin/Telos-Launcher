package de.mm20.launcher2.weather

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.nio.file.Paths
import java.util.zip.ZipInputStream

@Serializable
data class WeatherStorm(val id: String, val name: String, val classification: String? = null)

data class StormTrackPoint(val latitude: Double, val longitude: Double)

@Serializable internal data class WeatherStormFeed(val activeStorms: List<WeatherStorm>)

private const val USER_AGENT = "Telos-Launcher (https://github.com/koukomin/Telos-Launcher)"
private val stormId = Regex("^(AL|EP|CP)[0-9]{6}$")
private val lineString = Regex("<LineString\\b[^>]*>(.*?)</LineString>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val coordinates = Regex("<coordinates\\b[^>]*>([^<]*)</coordinates>", RegexOption.IGNORE_CASE)
private val spacing = Regex("\\s+")
private const val ZIP_LIMIT = 256 * 1024
private const val KML_LIMIT = 1024 * 1024

/** NOAA/NHC and CPHC live storm index, covering the Atlantic and eastern/central Pacific. */
suspend fun loadWeatherStorms(): List<WeatherStorm> = nwsClient
    .get("https://www.nhc.noaa.gov/CurrentStorms.json") { header("User-Agent", USER_AGENT) }
    .body<WeatherStormFeed>().activeStorms
    .filter { stormId.matches(it.id.uppercase(Locale.ROOT)) }
    .distinctBy { it.id.uppercase(Locale.ROOT) }
    .take(20)

suspend fun loadWeatherStormTrack(storm: WeatherStorm): List<StormTrackPoint> {
    val id = storm.id.uppercase(Locale.ROOT)
    require(stormId.matches(id))
    return nwsClient.prepareGet("https://www.nhc.noaa.gov/storm_graphics/api/${id}_TRACK_latest.kmz") {
        header("User-Agent", USER_AGENT)
    }.execute { response ->
        val channel = response.bodyAsChannel()
        val compressed = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        try {
            while (true) {
                val count = channel.readAvailable(buffer, 0, buffer.size)
                if (count < 0) break
                check(compressed.size() + count <= ZIP_LIMIT) { "NOAA KMZ exceeds size limit" }
                compressed.write(buffer, 0, count)
            }
        } finally {
            channel.cancel(null)
        }
        parseNoaaStormTrack(compressed.toByteArray())
    }
}

/** Reads one bounded KML document from memory. KMZ paths are never extracted to disk. */
internal fun parseNoaaStormTrack(kmz: ByteArray): List<StormTrackPoint> {
    require(kmz.size <= ZIP_LIMIT)
    ZipInputStream(ByteArrayInputStream(kmz)).use { zip ->
        repeat(16) {
            val entry = zip.nextEntry ?: return emptyList()
            val member = Paths.get(entry.name).normalize()
            require(!member.isAbsolute && !member.startsWith("..") && '\\' !in entry.name && ':' !in entry.name)
            // Limit skipped entries too: advancing an archive stream otherwise inflates them.
            val document = readLimited(zip)
            if (!entry.isDirectory && member.fileName.toString().endsWith(".kml", ignoreCase = true)) {
                val text = document.toString(Charsets.UTF_8)
                return lineString.findAll(text).mapNotNull { line ->
                    val points = coordinates.find(line.groupValues[1])?.groupValues?.get(1)?.trim()
                        ?: return@mapNotNull null
                    points.splitToSequence(spacing).take(300).mapNotNull point@{ row ->
                        val values = row.split(',', limit = 3)
                        val lon = values.firstOrNull()?.toDoubleOrNull() ?: return@point null
                        val lat = values.getOrNull(1)?.toDoubleOrNull() ?: return@point null
                        if (lon in -180.0..180.0 && lat in -90.0..90.0) StormTrackPoint(lat, lon) else null
                    }.toList()
                }.maxByOrNull { it.size }.orEmpty().takeIf { it.size >= 2 }.orEmpty()
            }
        }
        return emptyList()
    }
}

private fun readLimited(input: InputStream): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) return output.toByteArray()
        check(output.size() + count <= KML_LIMIT) { "NOAA KML exceeds size limit" }
        output.write(buffer, 0, count)
    }
}

fun unwrapTrackLongitudes(points: List<StormTrackPoint>): List<Double> {
    var previous = points.firstOrNull()?.longitude ?: return emptyList()
    return points.map { point ->
        var longitude = point.longitude
        while (longitude - previous > 180) longitude -= 360
        while (longitude - previous < -180) longitude += 360
        previous = longitude
        longitude
    }
}
