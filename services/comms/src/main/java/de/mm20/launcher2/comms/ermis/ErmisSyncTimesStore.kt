package de.mm20.launcher2.comms.ermis

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File

/** Optional bounded timing metadata; folder names are hashed and stay outside backups. */
internal class ErmisSyncTimesStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "ermis-sync-times.json"))

    fun read(): Map<String, Long> {
        val raw = try {
            file.openRead().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= 64 * 1024)
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } catch (_: java.io.FileNotFoundException) { return emptyMap() }
        val json = JSONObject(raw.toString(Charsets.UTF_8))
        val result = mutableMapOf<String, Long>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val time = json.optLong(key, 0)
            if (key.length <= 145 && time > 0) result[key] = time
        }
        return result.entries.sortedByDescending { it.value }.take(ErmisSyncTimePolicy.MAX_SYNC_TIMES)
            .associate { it.key to it.value }
    }

    fun write(times: Map<String, Long>) {
        val json = JSONObject()
        times.forEach { (key, time) -> json.put(key, time) }
        val out = file.startWrite()
        try {
            out.write(json.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (error: Exception) {
            file.failWrite(out)
            throw error
        }
    }
}
