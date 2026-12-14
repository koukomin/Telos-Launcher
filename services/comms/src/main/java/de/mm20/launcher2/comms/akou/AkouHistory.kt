package de.mm20.launcher2.comms.akou

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import org.json.JSONArray
import org.json.JSONObject

class AkouHistory(context: Context) {
    private val preferences = context.getSharedPreferences("akou_recognition", Context.MODE_PRIVATE).also {
        // The old AudD credential is no longer used by keyless fingerprint recognition.
        it.edit().remove("token").apply()
    }
    fun read(): List<RecognizedSong> = synchronized(lock) { readLocked() }

    private fun readLocked(): List<RecognizedSong> = runCatching {
        val array = JSONArray(preferences.getString("history", "[]"))
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            RecognizedSong(
                title = item.getString("title"),
                artist = item.getString("artist"),
                album = item.optString("album"),
                recognizedAt = item.getLong("at"),
                coverUrl = item.optString("coverUrl", ""),
                year = item.optString("year", ""),
            )
        }
    }.getOrDefault(emptyList())

    fun add(song: RecognizedSong): List<RecognizedSong> = synchronized(lock) {
        val entries = (listOf(song) + readLocked().filterNot { it.sameAs(song) }).take(100)
        write(entries)
        entries
    }

    fun remove(song: RecognizedSong): List<RecognizedSong> = synchronized(lock) {
        val entries = readLocked().filterNot { it.sameAs(song) }
        write(entries)
        entries
    }

    fun replaceAll(entries: List<RecognizedSong>): List<RecognizedSong> = synchronized(lock) {
        write(entries.take(100))
        entries.take(100)
    }

    /** Merge artwork into entries still present; newer additions, removals and metadata win. */
    fun mergeMetadata(updates: List<RecognizedSong>): List<RecognizedSong> = synchronized(lock) {
        val current = readLocked()
        val merged = current.map { entry ->
            val update = updates.firstOrNull { it.sameAs(entry) }
            if (update == null) entry else entry.copy(
                coverUrl = entry.coverUrl.ifBlank { update.coverUrl },
                year = entry.year.ifBlank { update.year },
            )
        }
        if (merged != current) write(merged)
        merged
    }

    fun clear() = synchronized(lock) { preferences.edit().remove("history").apply() }

    /** Emits after registration and whenever history changes, including writes by another screen. */
    fun changes(): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "history" || key == null) trySend(Unit)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    private fun write(entries: List<RecognizedSong>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("title", entry.title)
                    .put("artist", entry.artist)
                    .put("album", entry.album)
                    .put("at", entry.recognizedAt)
                    .put("coverUrl", entry.coverUrl)
                    .put("year", entry.year)
            )
        }
        preferences.edit().putString("history", array.toString()).apply()
    }

    private companion object { val lock = Any() }
}

internal fun RecognizedSong.sameAs(other: RecognizedSong): Boolean =
    recognizedAt == other.recognizedAt && title == other.title && artist == other.artist
