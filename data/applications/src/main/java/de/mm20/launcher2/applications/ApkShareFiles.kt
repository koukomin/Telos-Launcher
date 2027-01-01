package de.mm20.launcher2.applications

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val SHARE_PREFIX = "apk-share-"
private const val SHARE_RETENTION_MILLIS = 7L * 24 * 60 * 60 * 1000

internal data class PreparedApkShare(
    val file: File,
    val mime: String,
    private val directory: File,
) {
    fun discard() = deleteOwnedDirectory(directory)
}

/** A complete public APK set or no share at all. Each request owns a separate cache directory. */
internal fun prepareApkShare(
    cacheDir: File,
    packageName: String,
    versionName: String?,
    publicBasePath: String?,
    publicSplitPaths: List<String?>,
    expectedSplitCount: Int?,
    checkActive: () -> Unit = {},
): PreparedApkShare? {
    checkActive()
    if (publicBasePath.isNullOrBlank()) return null
    if (expectedSplitCount != null && publicSplitPaths.size != expectedSplitCount) return null
    if (publicSplitPaths.any { it.isNullOrBlank() }) return null
    val paths = (listOf(publicBasePath) + publicSplitPaths.filterNotNull())
    val parts = paths.map(::File)
    if (parts.any { !it.isFile || !it.canRead() || it.length() <= 0L }) return null
    if (parts.map { it.canonicalFile }.toSet().size != parts.size) return null
    if (parts.map { it.name }.toSet().size != parts.size) return null
    val sizes = parts.map { it.length() }
    val timestamps = parts.map { it.lastModified() }
    val root = File(cacheDir, "share")
    Files.createDirectories(root.toPath())
    pruneExpiredApkShares(root)
    val dir = Files.createTempDirectory(root.toPath(), SHARE_PREFIX).toFile()
    var complete = false
    try {
        val base = "${packageName}-${versionName.orEmpty()}".replace(Regex("[^A-Za-z0-9._-]"), "_").take(160)
        val single = parts.size == 1
        val output = File(dir, base + if (single) ".apk" else ".apks")
        fun copyPart(index: Int, sink: java.io.OutputStream) {
            val part = parts[index]
            var copied = 0L
            part.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    checkActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    copied += read
                    if (copied > sizes[index]) throw IOException("APK changed while being copied")
                    sink.write(buffer, 0, read)
                }
            }
            if (copied != sizes[index]) throw IOException("Incomplete APK copy")
        }

        if (single) {
            output.outputStream().buffered().use { copyPart(0, it) }
        } else {
            ZipOutputStream(output.outputStream().buffered()).use { zip ->
                parts.forEachIndexed { index, part ->
                    checkActive()
                    zip.putNextEntry(ZipEntry(part.name))
                    copyPart(index, zip)
                    zip.closeEntry()
                }
            }
        }
        checkActive()
        if (parts.indices.any { i -> parts[i].length() != sizes[i] || parts[i].lastModified() != timestamps[i] }) {
            throw IOException("APK set changed while being copied")
        }
        if (output.length() <= 0L) throw IOException("Empty APK share")
        complete = true
        return PreparedApkShare(output, if (single) "application/vnd.android.package-archive" else "application/zip", dir)
    } finally {
        if (!complete) deleteOwnedDirectory(dir)
    }
}

/** Cache files handed to another app must survive the chooser. Prune only our own old session
 * directories on future shares, not unrelated cache or still-current URIs. Android may reclaim
 * cache sooner. Never follow symbolic links when cleaning up.
 */
internal fun pruneExpiredApkShares(root: File, now: Long = System.currentTimeMillis()) {
    root.listFiles().orEmpty().filter {
        it.name.startsWith(SHARE_PREFIX) && Files.isDirectory(it.toPath(), NOFOLLOW_LINKS) &&
            now - it.lastModified() >= SHARE_RETENTION_MILLIS
    }.forEach(::deleteOwnedDirectory)
}

private fun deleteOwnedDirectory(dir: File) {
    // Cleanup is best effort; never delete through a symbolic link.
    runCatching {
        Files.walk(dir.toPath()).use { entries ->
            entries.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}
