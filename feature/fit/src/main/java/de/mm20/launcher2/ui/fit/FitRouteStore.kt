package de.mm20.launcher2.ui.fit

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Coordinates do not enter the journal or OS backups. */
internal class FitRouteStore(context: Context) {
    private val directory = File(context.applicationContext.noBackupFilesDir, "fit_routes")
    private val codec = ListSerializer(FitGpsPoint.serializer())
    private val cap = 1_572_864

    private fun file(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(directory, "$id.json")
    }

    fun save(id: String, points: List<FitGpsPoint>) {
        val target = file(id)
        require(points.size <= FitGpsMath.MaxPoints)
        require(points.all { it.latitude.isFinite() && it.latitude in -90.0..90.0 &&
            it.longitude.isFinite() && it.longitude in -180.0..180.0 && it.timeMs >= 0 })
        check(directory.isDirectory || directory.mkdirs())
        val bytes = Json.encodeToString(codec, points).encodeToByteArray()
        require(bytes.size <= cap)
        val atomic = AtomicFile(target)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
    }

    fun read(id: String): List<FitGpsPoint> = runCatching {
        val target = file(id)
        if (!target.isFile || target.length() > cap) emptyList()
        else Json.decodeFromString(codec, AtomicFile(target).readFully().decodeToString())
            .filter { it.latitude.isFinite() && it.latitude in -90.0..90.0 &&
                it.longitude.isFinite() && it.longitude in -180.0..180.0 && it.timeMs >= 0 }
            .take(FitGpsMath.MaxPoints)
    }.getOrDefault(emptyList())

    fun delete(id: String) {
        if (runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) {
            val target = file(id)
            AtomicFile(target).delete()
            check(!target.exists())
        }
    }
}
