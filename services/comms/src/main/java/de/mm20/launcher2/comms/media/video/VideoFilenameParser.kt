package de.mm20.launcher2.comms.media.video

import java.util.regex.Pattern

data class ParsedVideoInfo(
    val cleanTitle: String,
    val isSeries: Boolean,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    val rawName: String
)

object VideoFilenameParser {

    private val SEASON_EPISODE_PATTERNS = kotlin.collections.listOf(
        Pattern.compile("(?i)(.*?)[ ._\\-]+S(\\d{1,2})E(\\d{1,2})"),
        Pattern.compile("(?i)(.*?)[ ._\\-]+S(\\d{1,2})\\.E(\\d{1,2})"),
        Pattern.compile("(?i)(.*?)[ ._\\-]+(\\d{1,2})x(\\d{1,2})"),
        Pattern.compile("(?i)(.*?)[ ._\\-]+Season[ ._\\-](\\d{1,2})[ ._\\-]Episode[ ._\\-](\\d{1,2})")
    )

    private val YEAR_PATTERN = Pattern.compile("(?i)\\b(19\\d{2}|20\\d{2})\\b")

    private val RELEASE_TAGS_PATTERN = Pattern.compile(
        "(?i)\\b(1080p|720p|480p|2160p|4k|webrip|web-dl|web|bluray|bdrip|hdrip|brrip|dvdrip|x264|x265|hevc|h264|h265|aac|dts|5\\.1|7\\.1|repack|proper|remux|hdr|subbed|dubbed)\\b"
    )

    fun parse(filename: String): ParsedVideoInfo {
        val nameWithoutExt = filename.replace(Regex("(?i)\\.(mkv|mp4|avi|mov|webm|m4v|ts|mpg|mpeg|wmv|flv)$"), "")

        for (pattern in SEASON_EPISODE_PATTERNS) {
            val matcher = pattern.matcher(nameWithoutExt)
            if (matcher.find()) {
                val rawTitle = matcher.group(1) ?: ""
                val s = matcher.group(2)?.toIntOrNull()
                val e = matcher.group(3)?.toIntOrNull()
                val title = cleanTitle(rawTitle)
                val year = extractYear(nameWithoutExt)
                return ParsedVideoInfo(
                    cleanTitle = title,
                    isSeries = true,
                    season = s,
                    episode = e,
                    year = year,
                    rawName = filename
                )
            }
        }

        val year = extractYear(nameWithoutExt)
        var titlePart = nameWithoutExt
        if (year != null) {
            titlePart = titlePart.replace(year.toString(), " ")
        }
        val title = cleanTitle(titlePart)

        return ParsedVideoInfo(
            cleanTitle = title,
            isSeries = false,
            season = null,
            episode = null,
            year = year,
            rawName = filename
        )
    }

    private fun extractYear(text: String): Int? {
        val matcher = YEAR_PATTERN.matcher(text)
        var year: Int? = null
        while (matcher.find()) {
            val yStr = matcher.group(1)
            val y = yStr?.toIntOrNull()
            if (y != null && y in 1920..2030) {
                year = y
            }
        }
        return year
    }

    private fun cleanTitle(raw: String): String {
        return RELEASE_TAGS_PATTERN.matcher(raw)
            .replaceAll(" ")
            .replace('.', ' ')
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
