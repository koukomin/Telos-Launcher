package de.mm20.launcher2.applock

import android.content.Context
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import de.mm20.launcher2.preferences.applock.AppLockSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class IntruderPhoto(
    val uri: Uri,
    val displayName: String,
    val lastModified: Long,
    val managed: Boolean = false,
)

/**
 * Storage backend for intruder photos: either app-private internal storage (default, never
 * gallery-visible regardless of the visibility setting) or a user-picked SAF folder (which can
 * optionally be made gallery-visible via a .nomedia marker). All file/document I/O for the
 * feature goes through here so [IntruderPhotoManager] doesn't need to know which backend is
 * active.
 */
internal class IntruderPhotoStorage(
    private val context: Context,
    private val appLockSettings: AppLockSettings,
) {
    private val folderChangeMutex = Mutex()
    private val ownership = IntruderPhotoOwnership(File(context.noBackupFilesDir, "intruder_photo_ownership"))
    suspend fun write(bytes: ByteArray): Uri? = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) return@withContext null
        folderChangeMutex.withLock {
            val treeUri = customTreeUri()
            val name = "telos-intruder-${SimpleDateFormat(FILE_NAME_PATTERN, Locale.US).format(Date())}-${UUID.randomUUID()}.jpg"
            val managed = treeUri?.let { ensureManagedFolder(it) }
            if (managed != null) applyVisibilityLocked(managed, appLockSettings.intruderPhotoVisibleInGallery.first())
            val folder = managed?.toString() ?: internalDir().absolutePath
            val uri = if (treeUri == null) writeToInternal(name, bytes) else writeToTree(Uri.parse(folder), name, bytes)
            if (uri == null) null else try {
                ownership.recordCapture(IntruderPhotoOwnership.Capture(treeUri?.toString() ?: PRIVATE_ROOT, folder, uri.toString(), System.currentTimeMillis(), bytes.size.toLong(), intruderPhotoDigest(bytes)))
                uri
            } catch (e: Exception) {
                // An unregistered photo is left in place for manual review, never auto-deleted.
                Log.w(TAG, "Failed to record intruder photo ownership", e)
                null
            }
        }
    }

    suspend fun list(): List<IntruderPhoto> = withContext(Dispatchers.IO) {
        folderChangeMutex.withLock { listUnlocked() }
    }

    private suspend fun listUnlocked(): List<IntruderPhoto> {
        val treeUri = customTreeUri()
        if (treeUri == null) return listInternal()
        val folder = managedFolder(treeUri) ?: return emptyList()
        if (!isManagedFolderAvailable(treeUri, folder)) return emptyList()
        return listTree(folder).mapNotNull { photo ->
            val record = verifiedIntruderPhoto(ownership, treeUri.toString(), folder.toString(), photo.uri.toString()) {
                matchesCapture(photo.uri, it)
            }
            if (record != null) {
                photo.copy(lastModified = record.capturedAt, managed = true)
            } else null
        }
    }

    suspend fun delete(photo: IntruderPhoto) = withContext(Dispatchers.IO) {
        folderChangeMutex.withLock { deleteUnlocked(photo) }
    }

    private fun deleteUnlocked(photo: IntruderPhoto) {
        var deleted = false
        when (photo.uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> try {
                val record = ownership.capture(photo.uri.toString())
                val root = record?.root?.let(Uri::parse)
                val folder = root?.let(::managedFolder)
                if (record != null && root != null && folder != null && folder.toString() == record.folder &&
                    isManagedFolderAvailable(root, folder) && matchesCapture(photo.uri, record)) {
                    deleted = DocumentsContract.deleteDocument(context.contentResolver, photo.uri)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete intruder photo", e)
            }
            ContentResolver.SCHEME_FILE -> {
                val record = ownership.capture(photo.uri.toString())
                if (!photo.managed || (record != null && matchesCapture(photo.uri, record))) {
                    deleted = deleteInternalIntruderPhoto(internalDir(), photo.uri.path)
                }
            }
        }
        if (deleted) ownership.removeCapture(photo.uri.toString())
    }

    /** Refuse a confirmation for a different or changed list, while blocking folder changes. */
    suspend fun deleteAllIfUnchanged(expected: List<IntruderPhoto>): Boolean = withContext(Dispatchers.IO) {
        folderChangeMutex.withLock {
            deleteIntruderPhotosIfUnchanged(expected, { listUnlocked() }, { it }) { deleteUnlocked(it) }
        }
    }

    suspend fun deleteExpired(cutoff: Long) = withContext(Dispatchers.IO) {
        folderChangeMutex.withLock {
            listUnlocked().filter { isExpiredManagedIntruderPhoto(it.managed, it.lastModified, cutoff) }.forEach(::deleteUnlocked)
        }
    }

    /** Human-readable current storage location, for display in settings. */
    suspend fun displayPath(): String = withContext(Dispatchers.IO) {
        val treeUri = customTreeUri()
        if (treeUri != null) {
            try {
                val folder = managedFolder(treeUri)
                if (folder != null) documentIdDisplayPath(folder) ?: folder.toString()
                else documentIdDisplayPath(DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))) ?: treeUri.toString()
            } catch (_: Exception) { treeUri.toString() }
        } else {
            internalDir().absolutePath
        }
    }

    /**
     * Switches the storage location. The caller must obtain a persistable read/write grant for
     * [treeUri] first. The previous folder's grant is released after the new location is saved.
     * Existing photos are intentionally left where they are - this only changes
     * where *future* captures go; silently moving files across storage backends on every settings
     * change would be surprising.
     *
     * Returns the new display path after the preference has been committed.
     */
    suspend fun setCustomFolder(treeUri: Uri?): String = withContext(Dispatchers.IO) {
        folderChangeMutex.withLock {
            val previous = customTreeUri()
            val folder = treeUri?.let { ensureManagedFolder(it) }
            commitIntruderPhotoFolder(previous, treeUri, { selected ->
                appLockSettings.setIntruderPhotoStorageUriAndWait(selected?.toString())
            }) { old ->
                try {
                    context.contentResolver.releasePersistableUriPermission(old, URI_FLAGS)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to release uri permission for previous intruder photo folder", e)
                }
            }
            if (folder != null) {
                applyVisibilityLocked(folder, appLockSettings.intruderPhotoVisibleInGallery.first())
                documentIdDisplayPath(folder) ?: folder.toString()
            } else {
                internalDir().absolutePath
            }
        }
    }

    /**
     * Re-applies the given gallery-visibility preference to the active custom folder by adding
     * or removing a .nomedia marker file - a no-op when using the default internal storage,
     * which is never gallery-visible regardless of this marker.
     *
     * Takes [visible] as a parameter rather than reading [AppLockSettings.intruderPhotoVisibleInGallery]
     * itself: [de.mm20.launcher2.preferences.LauncherDataStore.update] is fire-and-forget, so a
     * caller that just wrote the new value and immediately re-read it back from the flow could
     * still observe the stale one.
     */
    suspend fun applyVisibility(visible: Boolean) = withContext(Dispatchers.IO) {
        folderChangeMutex.withLock {
            val treeUri = customTreeUri() ?: return@withLock
            val folder = managedFolder(treeUri) ?: return@withLock
            if (!isManagedFolderAvailable(treeUri, folder)) return@withLock
            applyVisibilityLocked(folder, visible)
        }
    }

    private fun applyVisibilityLocked(treeUri: Uri, visible: Boolean) {
        val existing = findChild(treeUri, NOMEDIA_NAME)
        if (visible) {
            if (existing != null && ownership.marker(treeUri.toString()) == existing.toString()) {
                try {
                    if (DocumentsContract.deleteDocument(context.contentResolver, existing)) ownership.removeMarker(treeUri.toString())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to remove .nomedia marker", e)
                }
            }
        } else if (existing == null) {
            safeCreateDocument(treeUri, NOMEDIA_NAME, "application/octet-stream")?.let {
                ownership.recordMarker(treeUri.toString(), it.toString())
            }
        }
    }

    private suspend fun customTreeUri(): Uri? =
        appLockSettings.intruderPhotoStorageUri.first()?.let {
            try {
                Uri.parse(it)
            } catch (e: Exception) {
                null
            }
        }

    private fun internalDir() = File(context.filesDir, "intruder_photos")

    private fun writeToInternal(name: String, bytes: ByteArray): Uri? {
        val file = writeIntruderPhoto(
            create = {
                val dir = internalDir()
                dir.mkdirs()
                File.createTempFile(name.removeSuffix(".jpg") + "-", ".jpg", dir)
            },
            open = { it.outputStream() },
            discard = { it.delete() },
            bytes = bytes,
            onFailure = { Log.w(TAG, "Failed to write intruder photo to internal storage", it) },
        ) ?: return null
        return Uri.fromFile(file)
    }

    private fun listInternal(): List<IntruderPhoto> =
        internalDir().listFiles()
            ?.filter { it.isFile && it.name != NOMEDIA_NAME }
            ?.map {
                val uri = Uri.fromFile(it)
                val record = verifiedIntruderPhoto(ownership, PRIVATE_ROOT, internalDir().absolutePath, uri.toString()) {
                    record -> matchesCapture(uri, record)
                }
                IntruderPhoto(uri, it.name, record?.capturedAt ?: it.lastModified(), record != null)
            }
            ?.sortedByDescending { it.lastModified }
            ?: emptyList()

    private fun writeToTree(treeUri: Uri, name: String, bytes: ByteArray): Uri? {
        return writeIntruderPhoto(
            create = { safeCreateDocument(treeUri, name, "image/jpeg") },
            open = { context.contentResolver.openOutputStream(it) },
            discard = { DocumentsContract.deleteDocument(context.contentResolver, it) },
            bytes = bytes,
            onFailure = { Log.w(TAG, "Failed to write intruder photo to custom folder", it) },
        )
    }

    private fun matchesCapture(uri: Uri, record: IntruderPhotoOwnership.Capture): Boolean {
        return try {
            val stream = if (uri.scheme == ContentResolver.SCHEME_FILE) {
                val file = File(uri.path ?: return false).canonicalFile
                if (file.parentFile != internalDir().canonicalFile || !file.isFile) return false
                file.inputStream()
            } else context.contentResolver.openInputStream(uri)
            matchesIntruderPhoto(stream, record)
        } catch (_: Exception) { false }
    }

    private fun listTree(treeUri: Uri): List<IntruderPhoto> {
        val childrenUri = childDocumentsUri(treeUri)
        val results = mutableListOf<IntruderPhoto>()
        try {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0)
                    val name = cursor.getString(1) ?: continue
                    val modified = cursor.getLong(2)
                    if (!isIntruderPhotoDocument(cursor.getString(3))) continue
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    results.add(IntruderPhoto(docUri, name, modified))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to list intruder photos in custom folder", e)
        }
        return results.sortedByDescending { it.lastModified }
    }

    private fun findChild(treeUri: Uri, name: String): Uri? {
        return try {
            context.contentResolver.query(
                childDocumentsUri(treeUri),
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                ),
                null, null, null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) == name) {
                        return DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            cursor.getString(0),
                        )
                    }
                }
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun managedFolder(treeUri: Uri): Uri? {
        return try {
            val value = ownership.folder(treeUri.toString()) ?: return null
            val folder = Uri.parse(value)
            if (folder.authority != treeUri.authority ||
                DocumentsContract.getTreeDocumentId(folder) != DocumentsContract.getTreeDocumentId(treeUri) ||
                DocumentsContract.getDocumentId(folder) == DocumentsContract.getTreeDocumentId(treeUri)) null else folder
        } catch (_: Exception) { null }
    }

    private fun ensureManagedFolder(treeUri: Uri): Uri {
        managedFolder(treeUri)?.let {
            if (!isManagedFolderAvailable(treeUri, it)) throw java.io.IOException("Managed photo folder is unavailable")
            return it
        }
        val root = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val name = "Telos Intruder Photos-${UUID.randomUUID()}"
        val created = safeCreateDocument(root, name, DocumentsContract.Document.MIME_TYPE_DIR)
            ?: throw java.io.IOException("Unable to create intruder photo folder")
        ownership.recordFolder(treeUri.toString(), created.toString(), name)
        return created
    }

    private fun isManagedFolderAvailable(treeUri: Uri, folder: Uri): Boolean {
        return try {
            val name = ownership.folderName(treeUri.toString()) ?: return false
            val root = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
            childDocuments(root)?.get(DocumentsContract.getDocumentId(folder)) ==
                IntruderDocumentInfo(name, DocumentsContract.Document.MIME_TYPE_DIR)
        } catch (_: Exception) { false }
    }

    /** Never open or remove a provider result that existed before this create request. */
    private fun safeCreateDocument(parent: Uri, name: String, mimeType: String): Uri? {
        return try {
            val before = childDocuments(parent) ?: return null
            val created = DocumentsContract.createDocument(context.contentResolver, parent, mimeType, name) ?: return null
            if (created.authority != parent.authority) return null
            val id = DocumentsContract.getDocumentId(created)
            val after = childDocuments(parent) ?: return null
            if (!isNewIntruderDocument(before, after, DocumentsContract.getDocumentId(parent), id, name, mimeType)) return null
            DocumentsContract.buildDocumentUriUsingTree(parent, id)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to create document in custom intruder photo folder", e)
            null
        }
    }

    private fun childDocuments(parent: Uri): Map<String, IntruderDocumentInfo>? = try {
        context.contentResolver.query(childDocumentsUri(parent), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { cursor ->
            buildMap { while (cursor.moveToNext()) cursor.getString(0)?.let { put(it, IntruderDocumentInfo(cursor.getString(1), cursor.getString(2))) } }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Failed to inspect intruder photo folder", e)
        null
    }

    private fun childDocumentsUri(treeUri: Uri) =
        DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri,
            DocumentsContract.getDocumentId(treeUri),
        )

    /** Best-effort human-readable rendering of a tree document id, typically shaped like
     * "primary:Pictures/MyFolder" (internal storage) or "1234-5678:MyFolder" (removable media). */
    private fun documentIdDisplayPath(treeUri: Uri): String? {
        return try {
            val docId = DocumentsContract.getDocumentId(treeUri)
            val storage = docId.substringBefore(':', "")
            val path = docId.substringAfter(':', docId)
            val storageLabel = if (storage.isEmpty() || storage == "primary") {
                "Internal storage"
            } else {
                "Storage $storage"
            }
            if (path.isEmpty()) storageLabel else "$storageLabel/$path"
        } catch (e: Exception) {
            null
        }
    }

    private companion object {
        private const val TAG = "IntruderPhotoStorage"
        private const val NOMEDIA_NAME = ".nomedia"
        private const val PRIVATE_ROOT = "app-private"
        private const val URI_FLAGS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        // SimpleDateFormat is not thread safe, so each write builds its own
        private const val FILE_NAME_PATTERN = "yyyy-MM-dd_HH-mm-ss-SSS"
    }
}
