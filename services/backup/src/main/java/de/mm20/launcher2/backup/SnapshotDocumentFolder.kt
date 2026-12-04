package de.mm20.launcher2.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** Publish completed snapshots via a SAF provider that supports document rename. */
class SnapshotDocumentFolder(context: Context, private val tree: Uri) {
    private val resolver: ContentResolver = context.contentResolver
    private val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    suspend fun publish(file: File, name: String) = withContext(Dispatchers.IO) {
        require(name.matches(Regex("[A-Za-z0-9._-]{1,120}\\.telosbak")))
        val temporary = DocumentsContract.createDocument(
            resolver, parent, "application/octet-stream", "telos-${UUID.randomUUID()}.tmp",
        ) ?: throw IOException("The provider could not create the snapshot")
        var published = false
        try {
            resolver.openOutputStream(temporary, "wt")?.use { out ->
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        out.write(buffer, 0, size)
                    }
                }
            } ?: throw IOException("The provider could not open the snapshot")
            ensureActive()
            if (DocumentsContract.renameDocument(resolver, temporary, name) == null) {
                throw IOException("The provider could not commit the snapshot")
            }
            published = true
        } finally {
            if (!published) runCatching { DocumentsContract.deleteDocument(resolver, temporary) }
        }
    }

    internal suspend fun pruneAutomatic(scheduleId: String, keep: Int) = withContext(Dispatchers.IO) {
        require(scheduleId.matches(Regex("[0-9a-f]{12}")))
        val autoName = Regex("telos-auto-$scheduleId-[0-9]{13}-[0-9a-f]{12}\\.telosbak")
        val id = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
        val documentId = DocumentsContract.Document.COLUMN_DOCUMENT_ID
        val displayName = DocumentsContract.Document.COLUMN_DISPLAY_NAME
        val snapshots = resolver.query(children, arrayOf(documentId, displayName), null, null, null)
            ?.use { cursor ->
                buildList<Pair<String, String>> {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1) ?: continue
                        val document = cursor.getString(0) ?: continue
                        if (name.matches(autoName)) add(name to document)
                    }
                }
            } ?: throw IOException("The provider could not list snapshots")
        snapshots.sortedByDescending { it.first }.drop(keep).forEach { (_, document) ->
            ensureActive()
            check(DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, document)))
        }
    }

}
