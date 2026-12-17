package de.mm20.launcher2.comms.radio

import de.mm20.launcher2.comms.model.RadioStation
import java.net.URI
import java.util.Locale

/** Safe artwork fallbacks for stations with an unavailable or missing catalog image. */
object RadioLogoFallbacks {
    private const val BEST_926_LOGO = "https://www.atticaradios.gr/content/images/covers/best-player.jpg"

    /** INVARIANT: A known logo is selected by the stream identity, never by a partial name. */
    fun knownLogo(station: RadioStation): String? {
        val uri = runCatching { URI(station.streamUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme !in setOf("http", "https") || uri.userInfo != null || uri.port != -1) return null
        return BEST_926_LOGO.takeIf {
            uri.host.equals("best.live24.gr", ignoreCase = true) && uri.rawPath == "/best1222"
        }
    }

    private fun streamIdentity(address: String): String? {
        val uri = runCatching { URI(address.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (scheme !in setOf("http", "https") || uri.userInfo != null) return null
        val port = when {
            uri.port == -1 -> ""
            uri.port == 80 && scheme == "http" -> ""
            uri.port == 443 && scheme == "https" -> ""
            else -> ":${uri.port}"
        }
        return host + port + uri.rawPath.orEmpty() + (uri.rawQuery?.let { "?$it" } ?: "")
    }

    /** Same provider entry, or the same stream and station name. */
    fun sameStation(first: RadioStation, second: RadioStation): Boolean {
        if (first.id.isNotBlank() && first.id == second.id) return true
        val firstStream = streamIdentity(first.streamUrl) ?: return false
        if (firstStream != streamIdentity(second.streamUrl)) return false
        val firstName = first.name.trim().replace(Regex("\\s+"), " ")
        val secondName = second.name.trim().replace(Regex("\\s+"), " ")
        return firstName.isNotBlank() && firstName.equals(secondName, ignoreCase = true)
    }

    fun remoteLogo(address: String): Boolean {
        val uri = runCatching { URI(address.trim()) }.getOrNull() ?: return false
        return uri.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") &&
            !uri.host.isNullOrBlank() && uri.userInfo == null
    }

    /** Reuse an image only from another result known to be the same station. */
    fun fillMissing(stations: List<RadioStation>): List<RadioStation> = stations.map { station ->
        if (station.faviconUrl.isNotBlank()) station else {
            val image = stations.firstOrNull { remoteLogo(it.faviconUrl) && sameStation(station, it) }?.faviconUrl
            if (image == null) station else station.copy(faviconUrl = image)
        }
    }
}
