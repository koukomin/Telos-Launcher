package de.mm20.launcher2.ui.sync

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File

/** Resolve only external-storage document trees that the CLI can address as filesystem paths. */
internal fun resolveDocumentTree(id: String, primary: File, volumes: Map<String, File>): File? {
    val volume = id.substringBefore(':')
    if (':' !in id) return null
    val root = (if (volume.equals("primary", true)) primary else volumes.entries.firstOrNull { it.key.equals(volume, true) }?.value)
        ?.canonicalFile ?: return null
    val relative = id.substringAfter(':')
    if (relative.startsWith('/') || relative.split('/').any { it == ".." || it == "." } || '\\' in relative || relative.any { it.isISOControl() }) return null
    val file = File(root, relative).canonicalFile
    return file.takeIf { it == root || it.path.startsWith(root.path.trimEnd('/') + "/") }
}

internal fun resolveDocumentTree(context: Context, uri: Uri): File? {
    if (uri.authority != "com.android.externalstorage.documents") return null
    val manager = context.getSystemService(StorageManager::class.java)
    val volumes = manager.storageVolumes.mapNotNull { volume ->
        val id = volume.uuid ?: return@mapNotNull null
        val path = if (Build.VERSION.SDK_INT >= 30) volume.directory else File("/storage/$id")
        path?.let { id to it }
    }.toMap()
    @Suppress("DEPRECATION")
    return runCatching { resolveDocumentTree(DocumentsContract.getTreeDocumentId(uri), Environment.getExternalStorageDirectory(), volumes) }.getOrNull()
}
