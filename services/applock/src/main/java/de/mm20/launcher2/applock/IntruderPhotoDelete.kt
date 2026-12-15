package de.mm20.launcher2.applock

import java.io.File

/** A document-provider directory is never an intruder-photo file. */
internal fun isIntruderPhotoDocument(mimeType: String?): Boolean =
    mimeType != android.provider.DocumentsContract.Document.MIME_TYPE_DIR

internal data class IntruderDocumentInfo(val name: String?, val mimeType: String?)

internal fun isNewIntruderDocument(
    before: Map<String, IntruderDocumentInfo>?, after: Map<String, IntruderDocumentInfo>?,
    parentId: String, id: String, expectedName: String, expectedMime: String,
): Boolean = before != null && after != null && id != parentId && id !in before &&
    after[id] == IntruderDocumentInfo(expectedName, expectedMime)

internal fun isExpiredManagedIntruderPhoto(managed: Boolean, capturedAt: Long, cutoff: Long): Boolean =
    managed && capturedAt > 0 && capturedAt < cutoff

/** Delete only a direct child of the launcher's private photo directory. */
internal fun deleteInternalIntruderPhoto(directory: File, path: String?): Boolean = try {
    if (path == null) false else {
        val file = File(path).canonicalFile
        file.parentFile == directory.canonicalFile && file.isFile && file.delete()
    }
} catch (_: Exception) {
    false
}

/** A destructive confirmation applies only to the list the user actually saw. */
internal suspend fun <T, K> deleteIntruderPhotosIfUnchanged(
    expected: List<T>,
    current: suspend () -> List<T>,
    key: (T) -> K,
    delete: suspend (T) -> Unit,
): Boolean {
    val actual = current()
    if (expected.groupingBy(key).eachCount() != actual.groupingBy(key).eachCount()) return false
    actual.forEach { delete(it) }
    return true
}
