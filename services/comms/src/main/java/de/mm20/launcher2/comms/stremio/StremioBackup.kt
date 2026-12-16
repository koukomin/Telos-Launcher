package de.mm20.launcher2.comms.stremio

import org.json.JSONArray
import org.json.JSONObject

class UnsupportedStremioBackupIdentifier : IllegalArgumentException()

/** A portable, explicitly selected local backup. Credentials, URLs and sync queues never enter it. */
internal object StremioBackup {
    const val MAX_BYTES = 4 * 1024 * 1024
    data class Contents(val library: List<LibraryEntry>, val watching: List<WatchProgress>)
    private val identifier = Regex("[A-Za-z0-9._:-]{1,512}")
    private fun id(value: String): String = value.also { if (!identifier.matches(it)) throw UnsupportedStremioBackupIdentifier() }
    private fun label(value: String): String = value.also { require(it.length <= 4096) }
    private fun number(value: Long): Long = value.also { require(it >= 0) }

    fun isSignedIn(account: String?, session: String): Boolean =
        account != null && !account.startsWith(StremioLocalProfiles.ACCOUNT_PREFIX) && session != "anonymous"

    fun encode(library: List<LibraryEntry>, watching: List<WatchProgress>): ByteArray {
        require(library.size <= 10_000 && watching.size <= StremioLibrary.MAX_HISTORY)
        val root = JSONObject().put("format", "telos-stremio").put("version", 1)
        root.put("library", JSONArray().also { array -> library.forEach { entry ->
            array.put(JSONObject().put("type", id(entry.type)).put("id", id(entry.id))
                .put("name", label(entry.name)).put("at", number(entry.addedAt)))
        } })
        root.put("watching", JSONArray().also { array -> watching.forEach { entry ->
            require(entry.videoIds.size <= 10_000 && entry.videoIds.sumOf(String::length) <= 64_000)
            array.put(JSONObject().put("type", id(entry.type)).put("id", id(entry.id)).put("name", label(entry.name))
                .put("video", id(entry.videoId)).put("videoTitle", label(entry.videoTitle)).put("at", number(entry.watchedAt))
                .put("position", number(entry.positionMs)).put("duration", number(entry.durationMs))
                .put("timeWatched", number(entry.timeWatchedMs)).put("completed", entry.completed)
                .put("videoIds", JSONArray(entry.videoIds.map(::id)))
                .put("percent", entry.resumePercent?.also { require(it.isFinite() && it in 0.0..100.0) } ?: JSONObject.NULL)
                .put("nextVideo", entry.nextVideoId?.let(::id) ?: JSONObject.NULL))
        } })
        return root.toString().toByteArray(Charsets.UTF_8).also { require(it.size <= MAX_BYTES) }
    }

    fun decode(bytes: ByteArray): Contents {
        require(bytes.size <= MAX_BYTES)
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        require(root.getString("format") == "telos-stremio" && root.getInt("version") == 1)
        val library = root.getJSONArray("library")
        val watching = root.getJSONArray("watching")
        require(library.length() <= 10_000 && watching.length() <= StremioLibrary.MAX_HISTORY)
        val saved = (0 until library.length()).map { index -> library.getJSONObject(index).let {
            LibraryEntry(id(it.getString("type")), id(it.getString("id")), label(it.getString("name")), null, number(it.getLong("at")))
        } }
        val history = (0 until watching.length()).map { index -> watching.getJSONObject(index).let {
            val ids = it.getJSONArray("videoIds")
            require(ids.length() <= 10_000)
            val order = (0 until ids.length()).map { i -> id(ids.getString(i)) }
            require(order.sumOf(String::length) <= 64_000)
            WatchProgress(id(it.getString("type")), id(it.getString("id")), label(it.getString("name")), null,
                id(it.getString("video")), label(it.getString("videoTitle")), number(it.getLong("at")), null,
                number(it.getLong("position")), number(it.getLong("duration")), number(it.getLong("timeWatched")),
                it.getBoolean("completed"), order,
                if (it.isNull("percent")) null else it.getDouble("percent").also { p -> require(p.isFinite() && p in 0.0..100.0) },
                if (it.isNull("nextVideo")) null else id(it.getString("nextVideo")))
        } }
        require(saved.distinctBy { it.type to it.id }.size == saved.size)
        require(history.distinctBy { it.type to it.id }.size == history.size)
        return Contents(saved, history)
    }
}
