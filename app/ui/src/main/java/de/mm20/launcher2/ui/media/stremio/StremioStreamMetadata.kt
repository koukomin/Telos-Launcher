package de.mm20.launcher2.ui.media.stremio

import de.mm20.launcher2.comms.stremio.StreamItem
import java.util.Locale

data class ParsedStreamMeta(
    val seeders: Int? = null,
    val sizeLabel: String? = null,
    val resolution: String? = null,
    val hdr: Boolean = false,
    val dolbyVision: Boolean = false,
    val cached: Boolean = false,
)

object StremioStreamMetadata {

    private val SEEDERS_REGEX = Regex(
        """(?:👤|👥|⬆|seeds?:?|seeders?:?|(?<![A-Za-z])S:)\s*(\d+)""",
        RegexOption.IGNORE_CASE,
    )

    private val SIZE_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s*(GB|GiB|MB|MiB)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val RES_REGEX = Regex(
        """\b(4K|2160p|1080p|720p|480p)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(stream: StreamItem): ParsedStreamMeta = parseText(
        listOfNotNull(stream.name, stream.description).joinToString(" "),
    )

    fun parseText(text: String): ParsedStreamMeta {
        if (text.isBlank()) return ParsedStreamMeta()
        val seeders = SEEDERS_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val sizeMatch = SIZE_REGEX.find(text)
        val sizeLabel = sizeMatch?.let { m ->
            val num = m.groupValues[1].replace(',', '.')
            val unit = when (m.groupValues[2].uppercase(Locale.ROOT)) {
                "GIB", "GB" -> "GB"
                else -> "MB"
            }
            "$num $unit"
        }
        val resRaw = RES_REGEX.find(text)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
        val resolution = when (resRaw) {
            "2160P", "4K" -> "4K"
            "1080P" -> "1080p"
            "720P" -> "720p"
            "480P" -> "480p"
            else -> null
        }
        val upper = text.uppercase(Locale.ROOT)
        val hdr = upper.contains("HDR")
        val dv = upper.contains("DOLBY VISION") || Regex("""\bDV\b""").containsMatchIn(upper)
        val cached = text.contains("⚡") ||
            Regex("""(?<![A-Za-z0-9])(RD\+|AD\+|PM\+|TB\+|DL\+|ED\+|OC\+|CACHED)(?![A-Za-z0-9])""", RegexOption.IGNORE_CASE).containsMatchIn(text)
        return ParsedStreamMeta(
            seeders = seeders,
            sizeLabel = sizeLabel,
            resolution = resolution,
            hdr = hdr,
            dolbyVision = dv,
            cached = cached,
        )
    }
}
