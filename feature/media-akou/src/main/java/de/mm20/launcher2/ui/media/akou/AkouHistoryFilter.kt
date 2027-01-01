package de.mm20.launcher2.ui.media.akou

import de.mm20.launcher2.comms.akou.RecognizedSong
import de.mm20.launcher2.comms.akou.canonicalAkouTrackUrl
import de.mm20.launcher2.comms.youtube.YouTubeEntry
import java.text.Normalizer

/** Tonos/diacritic-insensitive history search over title, artist and album. */
internal fun filterAkouHistory(entries: List<RecognizedSong>, query: String): List<RecognizedSong> {
    val needle = query.normalizeForSearch()
    if (needle.isBlank()) return entries
    return entries.filter { song ->
        listOf(song.title, song.artist, song.album).any { it.normalizeForSearch().contains(needle) }
    }
}

private fun String.normalizeForSearch(): String =
    Normalizer.normalize(trim().lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace('ς', 'σ')

/** Never label an arbitrary top search result as a resolved recognition. */
internal fun resolvedAkouTrackUrl(song: RecognizedSong, candidates: List<YouTubeEntry>): String? {
    val title = song.title.normalizeForSearch()
    val artist = song.artist.normalizeForSearch()
    if (title.isBlank() || artist.isBlank()) return null
    return candidates.firstNotNullOfOrNull { candidate ->
        val matching = candidate.title.normalizeForSearch() == title &&
            candidate.artist.normalizeForSearch().removeSuffix(" - topic").trim() == artist
        if (matching) canonicalAkouTrackUrl(candidate.url) else null
    }
}
