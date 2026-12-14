package de.mm20.launcher2.comms.scrobble

import android.content.SharedPreferences
import org.json.JSONArray

/** Preserves unreadable queue bytes while new entries are stored separately. */
internal class ScrobbleQueueStorage(
    private val prefs: SharedPreferences,
    private val encrypt: (String) -> String,
    private val decrypt: (String) -> String,
) {
    private val recoveryPrefix = "queue_unreadable_"

    private fun decode(raw: String): JSONArray? {
        if (raw.isEmpty()) return JSONArray()
        val text = if (raw.startsWith("[")) raw else runCatching { decrypt(raw) }.getOrDefault("")
        if (text.isBlank()) return null
        return runCatching { JSONArray(text) }.getOrNull()
    }

    private fun stored(entries: JSONArray): String {
        val text = entries.toString()
        return runCatching { encrypt(text).takeIf { it.isNotBlank() } ?: text }.getOrDefault(text)
    }

    fun read(): JSONArray {
        val current = decode(prefs.getString("queue", "").orEmpty()) ?: return JSONArray()
        val recoveredKeys = mutableListOf<String>()
        val recovered = mutableListOf<JSONArray>()
        for (key in prefs.all.keys.filter { it.startsWith(recoveryPrefix) }.sorted()) {
            val queue = decode(prefs.getString(key, "").orEmpty()) ?: break
            recoveredKeys += key
            recovered += queue
        }
        if (recovered.isEmpty()) return current
        val merged = JSONArray()
        for (queue in recovered + listOf(current)) for (i in 0 until queue.length()) merged.put(queue.opt(i))
        while (merged.length() > 500) merged.remove(0)
        // Never replace the preserved encrypted bytes with a plaintext fallback during recovery.
        val encrypted = runCatching { encrypt(merged.toString()).takeIf { it.isNotBlank() } }.getOrNull() ?: return current
        val editor = prefs.edit().putString("queue", encrypted)
        recoveredKeys.forEach(editor::remove)
        editor.apply()
        return merged
    }

    fun write(entries: JSONArray) {
        val raw = prefs.getString("queue", "").orEmpty()
        val editor = prefs.edit()
        if (decode(raw) == null) {
            val next = prefs.getLong("queue_recovery_sequence", 0L) + 1L
            editor.putString(recoveryPrefix + next.toString().padStart(20, '0'), raw)
            editor.putLong("queue_recovery_sequence", next)
        }
        editor.putString("queue", stored(entries)).apply()
    }

    fun clear() {
        val editor = prefs.edit().putString("queue", stored(JSONArray()))
            .putLong("queue_generation", prefs.getLong("queue_generation", 0L) + 1L)
        prefs.all.keys.filter { it.startsWith(recoveryPrefix) }.forEach(editor::remove)
        editor.apply()
    }

    fun hasUnavailableEntries(): Boolean =
        decode(prefs.getString("queue", "").orEmpty()) == null || prefs.all.keys.any { it.startsWith(recoveryPrefix) }
}
