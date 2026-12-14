package de.mm20.launcher2.store.action

import java.io.File

/** Keep the file available through validation and installation, and clean it up on every exit. */
internal suspend inline fun <T> withDownloadedApk(file: File, block: () -> T): T = try {
    block()
} finally {
    runCatching { if (file.exists()) file.delete() }
}
