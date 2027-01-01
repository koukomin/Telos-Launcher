package de.mm20.launcher2.services.files

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Counts archive entries and bytes actually written, even when archive sizes are unknown or dishonest. */
internal class ArchiveExtractionBudget(
    private val cancel: CancelFlag,
    private val maxEntries: Int = 100_000,
    private val maxFileBytes: Long = 16L * 1024 * 1024 * 1024,
    private val maxTotalBytes: Long = 64L * 1024 * 1024 * 1024,
    private val reserveBytes: Long = 64L * 1024 * 1024,
) {
    private var entries = 0
    private var total = 0L
    private var directoriesCreated = 0
    private var extractionRootPath: String? = null

    /** Bind the user-selected destination once; all later file and directory operations stay inside it. */
    fun begin(target: File): File {
        check(extractionRootPath == null)
        val root = target.canonicalFile
        createDirectories(root)
        extractionRootPath = root.path
        return root
    }

    private fun requireInsideRoot(dest: File, allowRoot: Boolean = false) {
        val rootPath = extractionRootPath ?: error("Archive extraction destination not initialized")
        val path = dest.canonicalPath
        if (allowRoot && path == rootPath) return
        if (!path.startsWith(rootPath.trimEnd(File.separatorChar) + File.separator) || path == rootPath) {
            throw IOException("Archive entry escapes the extraction folder")
        }
    }

    fun checkCancelled() {
        if (cancel.cancelled || Thread.currentThread().isInterrupted) throw IOException("Cancelled")
    }

    fun entry() {
        checkCancelled()
        if (++entries > maxEntries) throw IOException("Archive has too many entries")
    }

    /** Implicit parent folders count too; reject before exhausting the selected volume. */
    fun directory(dest: File) {
        requireInsideRoot(dest, allowRoot = true)
        createDirectories(dest)
    }

    private fun createDirectories(dest: File) {
        val missing = ArrayDeque<File>()
        var cursor: File? = dest.absoluteFile
        while (cursor != null && !cursor.exists()) {
            checkCancelled()
            missing.addFirst(cursor)
            cursor = cursor.parentFile
            if (missing.size > maxEntries - directoriesCreated) throw IOException("Archive has too many folders")
        }
        if (cursor?.isDirectory != true) throw IOException("Cannot create extraction folder")
        for (dir in missing) {
            checkCancelled()
            if (dir.parentFile?.usableSpace?.let { it < reserveBytes } != false) {
                throw IOException("Not enough free space to extract archive")
            }
            if (dir.mkdir()) directoriesCreated++
            else if (!dir.isDirectory) throw IOException("Cannot create extraction folder")
        }
    }

    /**
     * Publish only complete entries. A limit, I/O failure or cancellation never truncates an
     * existing destination or leaves a partially extracted file masquerading as a complete one.
     */
    fun write(
        dest: File,
        declaredSize: Long,
        replaceExisting: Boolean = true,
        progress: (Long) -> Unit = {},
        read: (ByteArray) -> Int,
    ) {
        checkCancelled()
        requireInsideRoot(dest)
        if (declaredSize > maxFileBytes || declaredSize > maxTotalBytes - total) {
            throw IOException("Archive extraction exceeds the size limit")
        }
        val parent = dest.parentFile ?: throw IOException("Missing extraction destination")
        directory(parent)
        requireInsideRoot(dest)
        if (parent.usableSpace < reserveBytes) throw IOException("Not enough free space to extract archive")
        val temp = Files.createTempFile(parent.toPath(), ".telos-extract-", ".tmp")
        try {
            var written = 0L
            val buffer = ByteArray(64 * 1024)
            Files.newOutputStream(temp).use { output ->
                while (true) {
                    checkCancelled()
                    val n = read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    checkCancelled()
                    if (n.toLong() > maxFileBytes - written || n.toLong() > maxTotalBytes - total) {
                        throw IOException("Archive extraction exceeds the size limit")
                    }
                    val free = parent.usableSpace
                    if (free < reserveBytes || n.toLong() > free - reserveBytes) {
                        throw IOException("Not enough free space to extract archive")
                    }
                    output.write(buffer, 0, n)
                    written += n
                    total += n
                    progress(n.toLong())
                }
            }
            checkCancelled()
            requireInsideRoot(dest)
            if (!replaceExisting) {
                Files.move(temp, dest.toPath()) // never overwrite a file created concurrently
            } else {
                try {
                    Files.move(temp, dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temp, dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
