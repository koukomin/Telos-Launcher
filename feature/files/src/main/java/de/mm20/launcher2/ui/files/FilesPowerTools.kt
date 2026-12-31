package de.mm20.launcher2.ui.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class FileChecksums(
    val md5: String,
    val sha1: String,
    val sha256: String,
)

data class BatchRenamePreview(
    val original: String,
    val renamed: String,
)

object FilesPowerTools {

    suspend fun computeChecksums(file: File): FileChecksums? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || !file.canRead()) return@withContext null
        runCatching {
            val md5 = MessageDigest.getInstance("MD5")
            val sha1 = MessageDigest.getInstance("SHA-1")
            val sha256 = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md5.update(buf, 0, read)
                    sha1.update(buf, 0, read)
                    sha256.update(buf, 0, read)
                }
            }
            FileChecksums(
                md5 = md5.digest().toHex(),
                sha1 = sha1.digest().toHex(),
                sha256 = sha256.digest().toHex(),
            )
        }.getOrNull()
    }

    fun previewBatchRename(
        names: List<String>,
        prefix: String = "",
        suffix: String = "",
        find: String = "",
        replace: String = "",
        appendIndex: Boolean = false,
        startIndex: Int = 1,
    ): List<BatchRenamePreview> = names.mapIndexed { idx, original ->
        val dot = original.lastIndexOf('.')
        val hasExt = dot > 0 && dot < original.lastIndex
        val base = if (hasExt) original.substring(0, dot) else original
        val ext = if (hasExt) original.substring(dot) else ""
        val replaced = if (find.isNotEmpty()) base.replace(find, replace) else base
        val num = if (appendIndex) "_${startIndex + idx}" else ""
        val renamed = "$prefix$replaced$suffix$num$ext"
        BatchRenamePreview(original = original, renamed = renamed)
    }

    /** Groups duplicate files by exact size + SHA-256 hash. */
    suspend fun findDuplicateFiles(files: List<File>): List<List<File>> = withContext(Dispatchers.IO) {
        val bySize = files.filter { it.isFile && it.length() > 0L }.groupBy { it.length() }.values.filter { it.size > 1 }
        val result = mutableListOf<List<File>>()
        for (group in bySize) {
            val byHash = group.groupBy { f -> computeChecksums(f)?.sha256.orEmpty() }
            byHash.filterKeys { it.isNotEmpty() }.values.filter { it.size > 1 }.forEach { result.add(it) }
        }
        result
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
