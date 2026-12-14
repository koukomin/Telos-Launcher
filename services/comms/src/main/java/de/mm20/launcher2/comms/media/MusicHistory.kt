package de.mm20.launcher2.comms.media

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors

/**
 * A tiny play history: how often and when each track (media store id) was started. Kept in its own
 * preferences file, local only; it feeds "Recently played" and "Quick picks". Additive, nothing else reads it.
 */
object MusicHistory {
    private const val PREFS = "telos_music_history"
    private const val KEY = "plays"
    private const val MAX = 2000
    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "music-history").apply { isDaemon = true } }
    private val mutableChanges = MutableStateFlow(0L)
    val changes = mutableChanges.asStateFlow()

    data class Entry(val count: Int, val lastPlayedMs: Long)

    /** Serialize disk work away from player callbacks; the application context survives the screen. */
    fun recordAsync(context: Context, id: Long) {
        val app = context.applicationContext
        runCatching { executor.execute { record(app, id); mutableChanges.update { it + 1 } } }
    }

    fun load(context: Context): Map<Long, Entry> = runCatching {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null).orEmpty()
        raw.lineSequence().mapNotNull { line ->
            val p = line.split(',')
            if (p.size != 3) return@mapNotNull null
            val id = p[0].toLongOrNull() ?: return@mapNotNull null
            val c = p[1].toIntOrNull() ?: return@mapNotNull null
            val t = p[2].toLongOrNull() ?: return@mapNotNull null
            id to Entry(c, t)
        }.toMap()
    }.getOrDefault(emptyMap())

    /** Counts one play of [id] and returns the new history */
    fun record(context: Context, id: Long, now: Long = System.currentTimeMillis()): Map<Long, Entry> {
        val map = load(context).toMutableMap()
        map[id] = Entry((map[id]?.count ?: 0) + 1, now)
        val kept = if (map.size > MAX) map.entries.sortedByDescending { it.value.lastPlayedMs }.take(MAX).associate { it.key to it.value } else map
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY, kept.entries.joinToString("\n") { "${it.key},${it.value.count},${it.value.lastPlayedMs}" })
                .apply()
        }
        return kept
    }
}
