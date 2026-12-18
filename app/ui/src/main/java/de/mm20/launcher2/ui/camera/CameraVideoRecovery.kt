package de.mm20.launcher2.ui.camera

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Private failed exports; only recognized files in these two directories can be saved or deleted. */
internal class CameraVideoRecoveryStore(
    private val durableDir: File,
    private val cacheDir: File,
    private val move: (File, File) -> Boolean = File::renameTo,
) {
    private val prefix = "telos-video-recovery-"

    fun entries(): List<File> = (listOf(durableDir, cacheDir).flatMap { it.listFiles()?.toList().orEmpty() } +
        unmoved.map(::File)).distinctBy { it.absolutePath }
        .filter { allowed(it) && it.isFile && it.length() > 0 }
        .sortedByDescending { it.lastModified() }

    /** Prefer a complete processed file; a failed transform supplies only the original capture. */
    fun retain(candidates: List<File>): File? {
        val staged = candidates.distinctBy { it.absolutePath }.filter { file ->
            file.isFile && file.length() > 0 && runCatching {
                file.canonicalFile.parentFile == cacheDir.canonicalFile &&
                    (file.name.startsWith("telos-video-capture-") || file.name.startsWith("telos-video-export-"))
            }.getOrDefault(false)
        }
        if (staged.isEmpty()) return null
        runCatching { durableDir.mkdirs() }
        for (candidate in staged) {
            for (dir in listOf(durableDir, cacheDir)) {
                if (!dir.isDirectory) continue
                val target = File(dir, "$prefix${UUID.randomUUID()}.mp4")
                if (!target.exists() && runCatching { move(candidate, target) }.getOrDefault(false)) {
                    staged.filter { it != candidate }.forEach { it.delete() }
                    return target
                }
            }
        }
        // Keep the preferred staging file accessible for this process even if storage cannot rename it.
        val fallback = staged.first()
        unmoved.add(fallback.canonicalPath)
        return fallback
    }

    fun save(file: File, openDestination: () -> OutputStream) {
        if (!allowed(file) || !file.isFile) throw IOException("Recovery file unavailable")
        file.inputStream().use { input -> openDestination().use { output -> input.copyTo(output) } }
        if (file.delete()) unmoved.remove(file.canonicalPath)
    }

    fun delete(file: File): Boolean {
        if (!allowed(file) || !file.isFile || !file.delete()) return false
        unmoved.remove(file.canonicalPath)
        return true
    }

    private fun allowed(file: File): Boolean = runCatching {
        val canonical = file.canonicalFile
        val recoveryName = file.name.startsWith(prefix) && canonical.name.startsWith(prefix) &&
            file.name.endsWith(".mp4") && canonical.name.endsWith(".mp4")
        val knownStaging = canonical.path in unmoved && canonical.parentFile == cacheDir.canonicalFile &&
            (canonical.name.startsWith("telos-video-capture-") || canonical.name.startsWith("telos-video-export-"))
        (recoveryName && (canonical.parentFile == durableDir.canonicalFile || canonical.parentFile == cacheDir.canonicalFile)) || knownStaging
    }.getOrDefault(false)

    companion object {
        private val unmoved = ConcurrentHashMap.newKeySet<String>()
        fun forContext(context: Context): CameraVideoRecoveryStore {
            val app = context.applicationContext
            return CameraVideoRecoveryStore(File(app.filesDir, "camera-video-recovery"), app.cacheDir)
        }
    }
}

/** Never discard either copy until publication or recovery has succeeded. */
internal fun <T> publishCreativeVideo(
    source: File,
    processed: File,
    cancelled: () -> Boolean,
    publish: (File) -> T,
    recover: (List<File>) -> Unit,
): Result<T>? {
    if (cancelled()) {
        source.delete(); processed.delete()
        return null
    }
    return try {
        val result = publish(processed)
        source.delete(); processed.delete()
        Result.success(result)
    } catch (failure: Exception) {
        if (cancelled()) {
            source.delete(); processed.delete()
            null
        } else {
            runCatching { recover(listOf(processed, source)) }
            Result.failure(failure)
        }
    }
}
