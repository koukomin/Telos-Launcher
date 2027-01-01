package de.mm20.launcher2.comms.akou

import android.content.Context
import de.mm20.launcher2.comms.youtube.flow.YouTubeLink
import de.mm20.launcher2.comms.youtube.flow.parseYouTubeLink
import org.json.JSONArray
import org.json.JSONObject

/** All history mutations share one lock, including operations from different screen instances. */
class AkouHistory(context: Context) {
    private val preferences = context.getSharedPreferences("akou_recognition", Context.MODE_PRIVATE).also {
        // The old AudD credential is no longer used by keyless fingerprint recognition.
        it.edit().remove("token").apply()
    }

    fun read(): List<RecognizedSong> = synchronized(lock) { readLocked() }

    fun add(song: RecognizedSong): List<RecognizedSong> = mutate { entries ->
        val existing = entries.firstOrNull { it.sameAs(song) }
        val added = if (existing == null) song else song.copy(
            pinned = existing.pinned,
            resolvedUrl = existing.resolvedUrl ?: song.resolvedUrl,
        )
        listOf(added) + entries.filterNot { it.sameAs(song) }
    }

    fun remove(song: RecognizedSong): List<RecognizedSong> =
        mutate { entries -> entries.filterNot { it.sameAs(song) } }

    /** Undo never overwrites an entry already re-added or changed in the meantime. */
    fun restore(song: RecognizedSong): List<RecognizedSong> =
        mutate { entries -> restoreAkouEntry(entries, song) }

    fun setPinned(song: RecognizedSong, pinned: Boolean): List<RecognizedSong> = mutate { entries ->
        val entry = entries.firstOrNull { it.sameAs(song) } ?: return@mutate entries
        restoreAkouEntry(entries.filterNot { it.sameAs(song) }, entry.copy(pinned = pinned))
    }

    fun resolveTrack(song: RecognizedSong, resolvedUrl: String): List<RecognizedSong> {
        val canonical = canonicalAkouTrackUrl(resolvedUrl) ?: return read()
        return mutate { entries ->
            entries.map { if (it.sameAs(song)) it.copy(resolvedUrl = canonical) else it }
        }
    }

    /** Delayed artwork lookup must not restore a song removed while the request was in flight. */
    fun mergeArtwork(enriched: List<RecognizedSong>): List<RecognizedSong> =
        mutate { entries ->
            entries.map { entry ->
                val updated = enriched.firstOrNull { it.sameAs(entry) } ?: return@map entry
                entry.copy(
                    coverUrl = entry.coverUrl.ifBlank { updated.coverUrl },
                    year = entry.year.ifBlank { updated.year },
                )
            }
        }

    fun replaceAll(entries: List<RecognizedSong>): List<RecognizedSong> = mutate { entries }

    fun clear() { synchronized(lock) { preferences.edit().remove("history").apply() } }

    private fun readLocked(): List<RecognizedSong> =
        decodeAkouHistory(preferences.getString("history", "[]").orEmpty())

    private fun mutate(transform: (List<RecognizedSong>) -> List<RecognizedSong>): List<RecognizedSong> =
        synchronized(lock) {
            val entries = retainAkouHistory(transform(readLocked()))
            preferences.edit().putString("history", encodeAkouHistory(entries)).apply()
            entries
        }

    private companion object { val lock = Any() }
}

fun RecognizedSong.sameAs(other: RecognizedSong?): Boolean =
    other != null && recognizedAt == other.recognizedAt && title == other.title && artist == other.artist

/** A collision-free, saveable Compose key; colons inside titles/artists cannot collide. */
fun RecognizedSong.historyKey(): String = "${recognizedAt}:${title.length}:${title}:${artist}"

/** Store only canonical public watch URLs, never signed playback URLs or private query tokens. */
fun canonicalAkouTrackUrl(raw: String?): String? =
    (raw?.let(::parseYouTubeLink) as? YouTubeLink.Video)?.let {
        "https://music.youtube.com/watch?v=${it.id}"
    }

private const val RECENT_LIMIT = 100

/** Pins are not evicted by normal recognition; the existing limit applies to unpinned history. */
internal fun retainAkouHistory(entries: List<RecognizedSong>): List<RecognizedSong> {
    val sorted = entries.distinctBy { it.historyKey() }
        .sortedWith(compareByDescending<RecognizedSong> { it.pinned }.thenByDescending { it.recognizedAt })
    return sorted.filter { it.pinned } + sorted.filterNot { it.pinned }.take(RECENT_LIMIT)
}

internal fun restoreAkouEntry(entries: List<RecognizedSong>, song: RecognizedSong): List<RecognizedSong> {
    if (entries.any { it.sameAs(song) }) return retainAkouHistory(entries)
    // Reserve room for the deleted entry even if a recognition arrived during the undo window.
    val retained = if (song.pinned) entries else entries.filter { it.pinned } +
        entries.filterNot { it.pinned }.sortedByDescending { it.recognizedAt }.take(RECENT_LIMIT - 1)
    return retainAkouHistory(listOf(song) + retained)
}

internal fun decodeAkouHistory(json: String): List<RecognizedSong> {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
    return retainAkouHistory((0 until array.length()).mapNotNull { index ->
        runCatching {
            val item = array.getJSONObject(index)
            RecognizedSong(
                title = item.getString("title"),
                artist = item.getString("artist"),
                album = item.optString("album"),
                recognizedAt = item.getLong("at"),
                coverUrl = item.optString("coverUrl", ""),
                year = item.optString("year", ""),
                pinned = item.optBoolean("pinned", false),
                resolvedUrl = canonicalAkouTrackUrl(item.optString("resolvedUrl", "")),
            )
        }.getOrNull()
    })
}

internal fun encodeAkouHistory(entries: List<RecognizedSong>): String = JSONArray().apply {
    retainAkouHistory(entries).forEach { entry ->
        put(JSONObject()
            .put("title", entry.title)
            .put("artist", entry.artist)
            .put("album", entry.album)
            .put("at", entry.recognizedAt)
            .put("coverUrl", entry.coverUrl)
            .put("year", entry.year)
            .put("pinned", entry.pinned)
            .put("resolvedUrl", canonicalAkouTrackUrl(entry.resolvedUrl).orEmpty()))
    }
}.toString()
