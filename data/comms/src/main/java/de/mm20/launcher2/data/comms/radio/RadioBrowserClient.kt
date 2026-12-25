package de.mm20.launcher2.data.comms.radio

import de.mm20.launcher2.comms.model.RadioStation
import de.mm20.launcher2.comms.radio.RadioLogoFallbacks
import io.ktor.client.*
import io.ktor.client.statement.bodyAsText
import io.ktor.client.plugins.timeout
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class RadioBrowserStation(
    val stationuuid: String,
    val name: String = "",
    val url_resolved: String = "",
    val url: String = "",
    val favicon: String? = "",
    val lastcheckok: Int = 1,
    val bitrate: Int = 0,
)

class RadioBrowserClient(private val httpClient: HttpClient) {

    private val json = de.mm20.launcher2.serialization.Json.Lenient

    // radio-browser.info runs several mirrors: the names behind its DNS round robin are looked up,
    // with fixed names as a fallback
    private val fallbackServers = listOf(
        "de1.api.radio-browser.info",
        "de2.api.radio-browser.info",
        "all.api.radio-browser.info",
    )
    private var discovered: List<String>? = null

    private suspend fun servers(): List<String> {
        val cached = discovered
        if (cached != null) return cached
        val found = withContext(Dispatchers.IO) {
            runCatching {
                java.net.InetAddress.getAllByName("all.api.radio-browser.info")
                    .mapNotNull { it.canonicalHostName?.takeIf { name -> name.endsWith("radio-browser.info") } }
                    .distinct()
                    .shuffled()
            }.getOrDefault(emptyList())
        }
        val list = (found + fallbackServers).distinct()
        if (found.isNotEmpty()) discovered = list
        return list
    }

    private fun mapStations(response: List<RadioBrowserStation>): List<RadioStation> {
        return RadioLogoFallbacks.fillMissing(
            response
                .filter { it.url_resolved.isNotBlank() || it.url.isNotBlank() }
                .sortedWith(
                    compareByDescending<RadioBrowserStation> { it.lastcheckok == 1 }
                        .thenByDescending {
                            val primary = it.url_resolved.ifBlank { it.url }
                            primary.startsWith("https://", ignoreCase = true)
                        }
                        .thenByDescending { it.bitrate }
                )
                .map {
                    val primary = it.url_resolved.ifBlank { it.url }.trim()
                    val fallback = it.url.trim().takeIf { u -> u.isNotBlank() && u != primary }
                    RadioStation(
                        id = it.stationuuid,
                        name = it.name.trim(),
                        streamUrl = primary,
                        faviconUrl = it.favicon.orEmpty(),
                        alternateStreams = listOfNotNull(fallback),
                    )
                }
        )
    }

    /** Throws when no server could be reached, so that the screen can tell the reason. */
    suspend fun searchStations(query: String): List<RadioStation> {
        val errors = ArrayList<String>()
        for (server in servers()) {
            try {
                val text = httpClient.get("https://$server/json/stations/search") {
                    header("User-Agent", "Telos Radio")
                    timeout {
                        requestTimeoutMillis = 15_000
                        connectTimeoutMillis = 6_000
                    }
                    url {
                        parameters.append("name", query)
                        parameters.append("limit", "50")
                        parameters.append("hidebroken", "true")
                        parameters.append("order", "clickcount")
                        parameters.append("reverse", "true")
                    }
                }.bodyAsText()

                // Decoded here with the generated serializer: asking Ktor for a List<...> failed on some
                // devices with "Serializer for class 'List' is not found"
                val response: List<RadioBrowserStation> = json.decodeFromString(
                    kotlinx.serialization.builtins.ListSerializer(RadioBrowserStation.serializer()), text
                )

                return mapStations(response)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                errors += server.substringBefore('.') + ": " + (e.message ?: e.javaClass.simpleName).take(60)
            }
        }
        throw java.io.IOException(errors.joinToString("; ").ifBlank { "no server reachable" })
    }

    /** Looks up current station records by radio-browser.info UUID in batches. */
    suspend fun getStationsByUuid(uuids: List<String>): List<RadioStation> {
        val clean = uuids.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("local-") }.distinct()
        if (clean.isEmpty()) return emptyList()
        val found = ArrayList<RadioStation>()
        for (chunk in clean.chunked(40)) {
            val joined = chunk.joinToString(",")
            for (server in servers()) {
                try {
                    val text = httpClient.get("https://$server/json/stations/byuuid") {
                        header("User-Agent", "Telos Radio")
                        timeout {
                            requestTimeoutMillis = 15_000
                            connectTimeoutMillis = 6_000
                        }
                        url {
                            parameters.append("uuids", joined)
                        }
                    }.bodyAsText()
                    val response: List<RadioBrowserStation> = json.decodeFromString(
                        kotlinx.serialization.builtins.ListSerializer(RadioBrowserStation.serializer()), text
                    )
                    found.addAll(mapStations(response.filter { it.lastcheckok != 0 }))
                    break
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // try the next mirror
                }
            }
        }
        return found
    }

    /** Counts a play for the station, as radio-browser.info asks apps to do */
    suspend fun countClick(stationUuid: String) {
        for (server in servers()) {
            try {
                httpClient.get("https://$server/json/url/$stationUuid") { header("User-Agent", "Telos Radio") }
                return
            } catch (e: Exception) {
                // try the next mirror
            }
        }
    }
}
