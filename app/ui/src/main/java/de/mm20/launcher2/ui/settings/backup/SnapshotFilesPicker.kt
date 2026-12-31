package de.mm20.launcher2.ui.settings.backup

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.backup.SNAPSHOT_REMOTE_SCHEME
import de.mm20.launcher2.backup.SnapshotRemoteFolders
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.services.files.FsEntry
import de.mm20.launcher2.services.files.joinPath
import de.mm20.launcher2.services.files.remote.ClientFactory
import de.mm20.launcher2.services.files.remote.ConnectionStore
import de.mm20.launcher2.services.files.remote.RemoteClient
import de.mm20.launcher2.services.files.remote.RemotePath
import de.mm20.launcher2.services.files.remote.RemoteRegistry
import de.mm20.launcher2.services.files.remote.RemoteType
import de.mm20.launcher2.services.files.remote.SmbLan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

internal data class SnapshotMountPath(val mountId: String, val path: String) {
    private fun connect(context: Context): RemoteClient {
        val connection = ConnectionStore(context).get(mountId)
            ?: throw IOException("The Telos Files connection was removed")
        require(connection.type in snapshotRemoteTypes)
        if (connection.type == RemoteType.Smb && connection.path.isBlank() &&
            SmbLan.parseHost(connection.host).second.isBlank()
        ) {
            require(!RemotePath.isRoot(path)) { "An SMB share must be selected" }
        }
        return ClientFactory.create(context, connection)
    }

    fun toScheduleUri(): Uri = Uri.Builder()
        .scheme(SNAPSHOT_REMOTE_SCHEME)
        .authority("files")
        .appendQueryParameter("mount", mountId)
        .appendQueryParameter("folder", RemotePath.innerOf(path))
        .build()

    suspend fun validate(context: Context) = withContext(Dispatchers.IO) {
        connect(context).use { it.list(RemotePath.innerOf(path)) }
        Unit
    }

    suspend fun prune(context: Context, prefix: String, keep: Int) = withContext(Dispatchers.IO) {
        require(prefix.matches(Regex("telos-auto-[0-9a-f]{12}-")))
        require(keep in 1..100)
        val automatic = Regex("${Regex.escape(prefix)}[0-9]{13}-[0-9a-f]{12}\\.telosbak")
        val folder = RemotePath.innerOf(path)
        connect(context).use { client ->
            client.list(folder)
                .filter { !it.isDir && !it.isLink && it.name.matches(automatic) }
                .map { it.name }
                .distinct()
                .sortedDescending()
                .drop(keep)
                .forEach { old ->
                    ensureActive()
                    if (!client.delete(joinPath(folder, old))) throw IOException("Could not remove an outdated snapshot")
                }
        }
    }

    companion object {
        fun fromScheduleUri(uri: Uri): SnapshotMountPath {
            require(uri.scheme == SNAPSHOT_REMOTE_SCHEME && uri.authority == "files")
            val mount = requireNotNull(uri.getQueryParameter("mount"))
            val folder = requireNotNull(uri.getQueryParameter("folder"))
            require(mount.isNotBlank() && '/' !in mount && folder.startsWith('/'))
            require(folder.split('/').none { it == "." || it == ".." || '\u0000' in it })
            return SnapshotMountPath(mount, RemotePath.build(mount, folder))
        }
    }

    fun open(context: Context): InputStream {
        val client = connect(context)
        try {
            return object : FilterInputStream(client.openRead(RemotePath.innerOf(path))) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        client.close()
                    }
                }
            }
        } catch (failure: Exception) {
            runCatching { client.close() }
            throw failure
        }
    }

    /** The completed file is exposed under its final name only after the upload finishes. */
    suspend fun publish(context: Context, file: File, filename: String) = withContext(Dispatchers.IO) {
        require(filename.matches(Regex("[A-Za-z0-9._-]{1,120}\\.telosbak")))
        connect(context).use { client ->
            val folder = RemotePath.innerOf(path)
            val uploading = joinPath(folder, "${UUID.randomUUID()}.telosbak.tmp")
            var published = false
            try {
                client.openWrite(uploading).use { output ->
                    file.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val size = input.read(buffer)
                            if (size < 0) break
                            output.write(buffer, 0, size)
                        }
                    }
                }
                ensureActive()
                if (!client.rename(uploading, joinPath(folder, filename))) {
                    throw IOException("Could not publish snapshot on remote storage")
                }
                published = true
            } finally {
                if (!published) runCatching { client.delete(uploading) }
            }
        }
    }

}

private val snapshotRemoteTypes = setOf(RemoteType.Smb, RemoteType.WebDav, RemoteType.Nextcloud)

val snapshotFilesModule = module {
    single<SnapshotRemoteFolders> { FilesSnapshotFolders(androidContext()) }
}

private class FilesSnapshotFolders(private val context: Context) : SnapshotRemoteFolders {
    override suspend fun validate(location: Uri) =
        SnapshotMountPath.fromScheduleUri(location).validate(context)

    override suspend fun publish(location: Uri, snapshot: File, name: String) =
        SnapshotMountPath.fromScheduleUri(location).publish(context, snapshot, name)

    override suspend fun prune(location: Uri, prefix: String, keep: Int) =
        SnapshotMountPath.fromScheduleUri(location).prune(context, prefix, keep)
}

private data class SnapshotMount(val id: String, val label: String, val chooseShare: Boolean)

@Composable
internal fun SnapshotFilesPicker(
    pickFolder: Boolean,
    onDismiss: () -> Unit,
    onSelected: (SnapshotMountPath) -> Unit,
) {
    val context = LocalContext.current
    var mounts by remember { mutableStateOf<List<SnapshotMount>?>(null) }
    var selectedMount by remember { mutableStateOf<SnapshotMount?>(null) }
    var path by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<FsEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        mounts = withContext(Dispatchers.IO) {
            ConnectionStore(context).all()
                .filter { it.type in snapshotRemoteTypes }
                .map {
                    SnapshotMount(
                        it.id,
                        it.name,
                        it.type == RemoteType.Smb && it.path.isBlank() && SmbLan.parseHost(it.host).second.isBlank(),
                    )
                }
        }
    }
    LaunchedEffect(path, reload) {
        val current = path ?: return@LaunchedEffect
        val mount = selectedMount ?: return@LaunchedEffect
        entries = null
        failed = false
        try {
            entries = withContext(Dispatchers.IO) {
                RemoteRegistry.fs(context, mount.id).list(current)
                    .filter { !it.isLink && (it.isDir || (!pickFolder && it.name.endsWith(".telosbak", true))) }
                    .sortedWith(compareByDescending<FsEntry> { it.isDir }.thenBy { it.name.lowercase() })
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val mount = selectedMount
    val current = path
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(if (pickFolder) I18nR.string.snapshot_export_remote else I18nR.string.snapshot_import_remote)) },
        text = {
            Column {
                if (mount == null) {
                    val available = mounts
                    when {
                        available == null -> CircularProgressIndicator()
                        available.isEmpty() -> Text(stringResource(I18nR.string.snapshot_no_mounts))
                        else -> LazyColumn(Modifier.heightIn(max = 300.dp)) {
                            items(available, key = { it.id }) { item ->
                                TextButton(
                                    onClick = {
                                        selectedMount = item
                                        entries = null
                                        failed = false
                                        path = RemotePath.build(item.id, "/")
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(item.label) }
                            }
                        }
                    }
                } else if (current != null) {
                    Text("${mount.label} · ${RemotePath.innerOf(current)}", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        entries = null
                        failed = false
                        if (RemotePath.isRoot(current)) {
                            selectedMount = null
                            path = null
                        } else {
                            path = RemotePath.build(mount.id, RemotePath.innerOf(current).substringBeforeLast('/'))
                        }
                    }) { Text("..") }
                    val listing = entries
                    when {
                        failed -> {
                            Text(stringResource(I18nR.string.snapshot_failed))
                            TextButton(onClick = { reload++ }) { Text(stringResource(I18nR.string.au3_sysa_try_again)) }
                        }
                        listing == null -> CircularProgressIndicator()
                        listing.isEmpty() && !pickFolder -> Text(stringResource(I18nR.string.snapshot_no_files))
                        listing.isNotEmpty() -> LazyColumn(Modifier.heightIn(max = 260.dp)) {
                            items(listing) { entry ->
                                TextButton(
                                    onClick = {
                                        if (entry.isDir) {
                                            entries = null
                                            path = entry.path
                                        } else {
                                            onSelected(SnapshotMountPath(mount.id, entry.path))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(if (entry.isDir) "${entry.name}/" else entry.name) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (pickFolder && mount != null && current != null) {
                TextButton(enabled = entries != null && !failed && (!mount.chooseShare || !RemotePath.isRoot(current)),
                    onClick = { onSelected(SnapshotMountPath(mount.id, current)) }) {
                    Text(stringResource(I18nR.string.hf_remote_choose_folder))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}
