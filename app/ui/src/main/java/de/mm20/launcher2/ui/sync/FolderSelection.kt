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

internal data class SyncVolume(val id: String, val label: String, val path: File, val removable: Boolean)

internal fun listSyncVolumes(context: Context): List<SyncVolume> {
    val manager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
    return manager.storageVolumes.mapNotNull { volume ->
        val path = (if (Build.VERSION.SDK_INT >= 30) volume.directory else when {
            volume.isPrimary -> Environment.getExternalStorageDirectory()
            volume.uuid != null -> File("/storage/${volume.uuid}")
            else -> null
        })?.canonicalFile ?: return@mapNotNull null
        if (!path.exists()) return@mapNotNull null
        val removable = volume.isRemovable
        val label = volume.getDescription(context).orEmpty().ifBlank {
            if (removable) "SD" else "Internal"
        }
        SyncVolume(volume.uuid ?: if (volume.isPrimary) "primary" else path.name, label, path, removable)
    }.distinctBy { it.path.path }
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
