package de.mm20.launcher2.ui.screenshot

import java.io.File

private fun partialScreenshotDirectory(cache: File) = File(cache, "partial-screenshots")

internal fun reservePartialScreenshot(cache: File): File {
    val directory = partialScreenshotDirectory(cache).apply { mkdirs() }
    return File.createTempFile("partial_", ".png", directory)
}

/** The editor owns this temporary file and can remove it when the activity finishes. */
internal fun findPartialScreenshot(cache: File, path: String): File? = runCatching {
    val directory = partialScreenshotDirectory(cache).canonicalFile
    val file = File(path).canonicalFile
    file.takeIf {
        it.parentFile == directory && it.name.startsWith("partial_") &&
            it.extension == "png" && it.isFile
    }
}.getOrNull()
