package de.mm20.launcher2.comms.media.video

import java.io.File
import kotlin.collections.listOf
import kotlin.sequences.toList
import kotlin.text.Regex
import kotlin.text.RegexOption

data class NfoMeta(
    val title: String? = null,
    val year: Int? = null,
    val plot: String? = null,
    val rating: Double? = null,
    val genres: List<String> = emptyList(),
)

/** Parses Kodi / NFO sidecar files (`movie.nfo`, `file.nfo`, `tvshow.nfo`) */
object NfoParser {

    fun parse(file: File): NfoMeta? {
        if (!file.exists() || !file.isFile) return null
        val text = kotlin.runCatching { file.readText() }.getOrNull() ?: return null
        val title = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)?.trim()
        val year = Regex("<year>(\\d{4})</year>").find(text)?.groupValues?.get(1)?.toIntOrNull()
        val plot = Regex("<plot>(.*?)</plot>", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)?.trim()
        val rating = Regex("<rating>(.*?)</rating>").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val genres = Regex("<genre>(.*?)</genre>").findAll(text).map { it.groupValues.get(1).trim() }.toList()

        return NfoMeta(
            title = title,
            year = year,
            plot = plot,
            rating = rating,
            genres = genres,
        )
    }

    /** Finds a sidecar `.nfo` or artwork file (`poster.jpg`, `fanart.jpg`) near a video file */
    fun findSidecarArtwork(videoFile: File): File? {
        val dir = videoFile.parentFile ?: return null
        val baseName = videoFile.nameWithoutExtension
        val candidates = listOf(
            File(dir, "$baseName.jpg"),
            File(dir, "$baseName.png"),
            File(dir, "poster.jpg"),
            File(dir, "poster.png"),
            File(dir, "fanart.jpg"),
            File(dir, "fanart.png"),
            File(dir, "folder.jpg"),
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
    }
}
