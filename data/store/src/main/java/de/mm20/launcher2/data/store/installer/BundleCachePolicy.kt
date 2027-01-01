package de.mm20.launcher2.data.store.installer

import java.io.File

/** Only owned, stale and inactive preview directories are eligible for removal. */
internal fun staleBundleDirectories(
    parent: File,
    nowMs: Long,
    maxAgeMs: Long,
    activePaths: Set<String>,
): List<File> = parent.listFiles().orEmpty().filter {
    it.isDirectory &&
        it.name.startsWith("bundle_") &&
        it.absolutePath !in activePaths &&
        nowMs - it.lastModified() > maxAgeMs
}
