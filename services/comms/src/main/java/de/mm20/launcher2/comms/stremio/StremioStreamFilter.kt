package de.mm20.launcher2.comms.stremio

import kotlin.comparisons.compareByDescending
import kotlin.comparisons.thenByDescending

/** Optional metadata-only preferences. Missing data stays visible; empty results fall back to all sources. */
object StremioStreamFilter {
    private val resolution = Regex("(?i)\\b(2160|1440|1080|720|480|360)p?\\b|4K\\b")
    private val screener = Regex("(?i)\\b(CAM|HDCAM|HDTS|TELESYNC|SCREENER|DVDSCR)\\b")
    private val size = Regex("(?i)(\\d+(?:[.,]\\d+)?)\\s*(GiB|GB|MiB|MB)\\b")
    private val seeders = Regex("(?i)(?:👤|👥|seeders?|seeds?|S:)\\s*(\\d+)")

    fun extractResolution(stream: StreamItem): Int {
        val text = listOfNotNull(stream.name, stream.description, stream.filename).joinToString(" ")
        if (text.contains("4K", ignoreCase = true) || text.contains("2160", ignoreCase = true)) return 2160
        val height = resolution.find(text)?.groupValues?.get(1)?.toIntOrNull()
        return height ?: 0
    }

    fun extractSeeders(stream: StreamItem): Int {
        val text = listOfNotNull(stream.name, stream.description, stream.filename).joinToString(" ")
        val match = seeders.find(text)
        return match?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    fun sortStreams(streams: List<StreamItem>, lastUsedKey: String? = null): List<StreamItem> {
        return streams.sortedWith(
            compareByDescending<StreamItem> { it.streamKey() == lastUsedKey }
                .thenByDescending { it.kind != StreamItem.Kind.Unsupported }
                .thenByDescending { extractResolution(it) }
                .thenByDescending { extractSeeders(it) }
        )
    }

    fun apply(streams: List<StreamItem>, settings: StremioPlaybackSettings, fallback: Boolean = true): List<StreamItem> {
        val filtered = streams.filter { stream ->
            val text = listOfNotNull(stream.name, stream.description, stream.filename).joinToString(" ")
            val height = extractResolution(stream)
            val sizeMatch = size.find(text)
            val bytes = stream.sizeBytes ?: sizeMatch?.let {
                val value = it.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@let null
                (value * if (it.groupValues[2].startsWith("G", true)) 1024 * 1024 * 1024 else 1024 * 1024).toLong()
            }
            (!settings.hideScreeners || !screener.containsMatchIn(text)) &&
                (settings.resolution == 0 || height == 0 || height == settings.resolution) &&
                (settings.maxSizeGb == 0 || bytes == null || bytes <= settings.maxSizeGb.toLong() * 1024 * 1024 * 1024)
        }
        val result = if (fallback && filtered.isEmpty()) streams else filtered
        return sortStreams(result)
    }
}
