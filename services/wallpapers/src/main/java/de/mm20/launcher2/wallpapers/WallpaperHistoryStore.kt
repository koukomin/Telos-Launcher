package de.mm20.launcher2.wallpapers

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class WallpaperMediaType {
    Image,
    Video,
    Gif,
}

data class WallpaperHistoryEntry(
    val id: String,
    val name: String,
    val mediaType: WallpaperMediaType,
    val filePath: String,
    val timestamp: Long,
)

class WallpaperHistoryStore(private val context: Context) {
    private val dir = File(context.filesDir, "wallpapers/history_library")
    private val jsonFile = File(context.filesDir, "wallpapers/history.json")

    private val _entries = MutableStateFlow<List<WallpaperHistoryEntry>>(emptyList())
    val entries: StateFlow<List<WallpaperHistoryEntry>> = _entries.asStateFlow()

    init {
        loadHistory()
    }

    fun loadHistory() {
        if (!jsonFile.exists()) {
            _entries.value = emptyList()
            return
        }
        val list = mutableListOf<WallpaperHistoryEntry>()
        runCatching {
            val json = JSONArray(jsonFile.readText())
            for (i in 0 until json.length()) {
                val obj = json.getJSONObject(i)
                val file = File(obj.getString("filePath"))
                if (file.exists()) {
                    list.add(
                        WallpaperHistoryEntry(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            mediaType = WallpaperMediaType.valueOf(obj.optString("mediaType", "Video")),
                            filePath = file.absolutePath,
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        )
                    )
                }
            }
        }
        _entries.value = list.sortedByDescending { it.timestamp }
    }

    private fun saveHistory(list: List<WallpaperHistoryEntry>) {
        runCatching {
            val array = JSONArray()
            list.forEach { entry ->
                array.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("name", entry.name)
                        put("mediaType", entry.mediaType.name)
                        put("filePath", entry.filePath)
                        put("timestamp", entry.timestamp)
                    }
                )
            }
            jsonFile.parentFile?.mkdirs()
            jsonFile.writeText(array.toString(2))
        }
        _entries.value = list.sortedByDescending { it.timestamp }
    }

    suspend fun addEntry(uri: Uri, name: String, mediaType: WallpaperMediaType): WallpaperHistoryEntry? =
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val id = "wp_${System.currentTimeMillis()}"
            val ext = when (mediaType) {
                WallpaperMediaType.Gif -> ".gif"
                WallpaperMediaType.Image -> ".png"
                WallpaperMediaType.Video -> ".mp4"
            }
            val dest = File(dir, "$id$ext")
            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                dest.exists() && dest.length() > 0
            }.getOrDefault(false)

            if (!copied) return@withContext null

            val entry = WallpaperHistoryEntry(
                id = id,
                name = name,
                mediaType = mediaType,
                filePath = dest.absolutePath,
                timestamp = System.currentTimeMillis(),
            )
            val updated = _entries.value.filterNot { it.id == id }.toMutableList()
            updated.add(0, entry)
            saveHistory(updated)
            entry
        }

    suspend fun removeEntry(id: String) = withContext(Dispatchers.IO) {
        val target = _entries.value.find { it.id == id }
        if (target != null) {
            runCatching { File(target.filePath).delete() }
            val updated = _entries.value.filterNot { it.id == id }
            saveHistory(updated)
        }
    }
}
