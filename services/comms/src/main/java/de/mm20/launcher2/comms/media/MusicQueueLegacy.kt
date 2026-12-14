package de.mm20.launcher2.comms.media

import org.json.JSONArray
import java.security.MessageDigest

/** Read older SharedPreferences snapshots without mapping a saved position onto another track. */
internal object MusicQueueLegacy {
    fun read(raw: String?, version: Long, current: Int, position: Long, shuffle: Boolean, repeat: Int): MusicQueueState? = runCatching {
        if (raw == null) return MusicQueueState(version, emptyList(), -1, 0, false, 0)
        val array = JSONArray(raw)
        if (array.length() == 0) return MusicQueueState(version, emptyList(), -1, 0, false, 0)
        val selected = MusicQueueSnapshotPlan.select(array.length(), current, array.length()) { index ->
            val item = array.optJSONObject(index) ?: return@select null
            val uri = item.optString("uri").takeIf { it.isNotBlank() } ?: return@select null
            MusicQueueTrack(item.optString("id"), uri, item.optString("title"), item.optString("artist"),
                item.optString("album"), item.optString("art"))
        } ?: return null
        MusicQueueState(version, selected.items, selected.currentIndex, position.coerceAtLeast(0), shuffle,
            repeat.takeIf { it in 0..2 } ?: 0)
    }.getOrNull()

    fun newest(full: MusicQueueState?, legacy: MusicQueueState?, legacyVersion: Long): MusicQueueState? =
        if (full != null && full.version >= legacyVersion) full else legacy

    /** Detect edits made by an older app version that does not update the generation marker. */
    fun fingerprint(raw: String?, current: Int, position: Long, shuffle: Boolean, repeat: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(value: String) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            digest.update(byteArrayOf((bytes.size ushr 24).toByte(), (bytes.size ushr 16).toByte(),
                (bytes.size ushr 8).toByte(), bytes.size.toByte()))
            digest.update(bytes)
        }
        digest.update((if (raw == null) 0 else 1).toByte())
        if (raw != null) add(raw)
        add(current.toString()); add(position.toString()); add(shuffle.toString()); add(repeat.toString())
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
