package de.mm20.launcher2.services.files

import java.util.Locale

/** One file or folder in a listing. */
data class FsEntry(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
    /** Like "rwxr-xr-x", empty when unknown */
    val permissions: String = "",
    val owner: String = "",
    val isLink: Boolean = false,
    val linkTarget: String? = null,
) {
    val extension: String get() = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val hidden: Boolean get() = name.startsWith(".")
}

fun parentOf(path: String): String? {
    if (path == "/" || path.isEmpty()) return null
    val trimmed = path.trimEnd('/')
    val parent = trimmed.substringBeforeLast('/', "")
    return parent.ifEmpty { "/" }
}

fun nameOf(path: String): String = path.trimEnd('/').substringAfterLast('/').ifEmpty { "/" }

fun joinPath(dir: String, name: String): String = if (dir.endsWith("/")) dir + name else "$dir/$name"
