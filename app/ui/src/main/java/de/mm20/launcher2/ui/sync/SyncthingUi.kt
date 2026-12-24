package de.mm20.launcher2.ui.sync

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberSectionLabel
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SyncthingHome() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember { SyncthingEngine(context) }
    var deviceId by remember { mutableStateOf("") }
    var folders by remember { mutableStateOf(listOf<SyncthingFolder>()) }
    var devices by remember { mutableStateOf(listOf<SyncthingDevice>()) }
    var pending by remember { mutableStateOf(listOf<SyncthingPending>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var share by remember { mutableStateOf(false) }
    var receive by remember { mutableStateOf<SyncthingPending?>(null) }
    var peer by remember { mutableStateOf("") }
    fun reload() {
        loading = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val status = engine.status().getOrThrow()
                    deviceId = status.first
                    folders = status.second
                    devices = engine.devices()
                    pending = engine.pending()
                }
                error = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = context.getString(I18nR.string.telos_sync_syncthing_error)
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(Unit) { reload() }
    if (loading && folders.isEmpty() && error == null) {
        Text(stringResource(I18nR.string.telos_sync_syncthing_starting))
        LinearProgressIndicator(Modifier.fillMaxWidth())
        return
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Column(Modifier.fillMaxWidth().telosTechSurface().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SyncIcon(BaseR.drawable.share_24px)
            Column(Modifier.weight(1f)) {
                Text(stringResource(I18nR.string.telos_sync_this_device), style = MaterialTheme.typography.titleMedium)
                Text(deviceId.ifBlank { "…" }, style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedButton({
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText("Syncthing", deviceId))
            Toast.makeText(context, I18nR.string.telos_shizuku_copied, Toast.LENGTH_SHORT).show()
        }, enabled = deviceId.isNotBlank()) { Text(stringResource(I18nR.string.telos_sync_copy_id)) }
    }
    TelosCyberSectionLabel(stringResource(I18nR.string.telos_sync_folders, folders.size))
    folders.forEach { folder ->
        Column(Modifier.fillMaxWidth().telosTechSurface().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SyncIcon(BaseR.drawable.folder_24px)
                Column {
                    Text(folder.label.ifBlank { folder.id }, style = MaterialTheme.typography.titleMedium)
                    Text(folder.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    Button({ share = true }, Modifier.fillMaxWidth()) { Text(stringResource(I18nR.string.telos_sync_share_local)) }
    TelosCyberSectionLabel(stringResource(I18nR.string.telos_sync_devices, devices.size))
    Text(stringResource(I18nR.string.telos_sync_add_device_hint), style = MaterialTheme.typography.bodySmall)
    Field(stringResource(I18nR.string.telos_sync_device_id), peer) { peer = it }
    OutlinedButton({
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { engine.addDevice(peer, "") } }
            peer = ""
            reload()
        }
    }, enabled = peer.length >= 16) { Text(stringResource(I18nR.string.telos_sync_add_device)) }
    devices.forEach { Text("• ${it.name}", style = MaterialTheme.typography.bodyMedium) }
    if (pending.isNotEmpty()) {
        TelosCyberSectionLabel(stringResource(I18nR.string.telos_sync_pending_folders))
        pending.forEach { item ->
            OutlinedButton({ receive = item }, Modifier.fillMaxWidth()) { Text(item.label.ifBlank { item.id }) }
        }
    }
    if (share) FolderWizard(send = true, receive = true, onDismiss = { share = false }) { label, path, type ->
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { engine.shareFolder(label, path, type, devices.map { it.id }) } }
            share = false
            reload()
        }
    }
    receive?.let { item ->
        FolderWizard(send = false, receive = true, onDismiss = { receive = null }) { _, path, type ->
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { engine.acceptPending(item, path, type) } }
                receive = null
                reload()
            }
        }
    }
}

@Composable
private fun FolderWizard(send: Boolean, receive: Boolean, onDismiss: () -> Unit, save: (String, String, String) -> Unit) {
    val context = LocalContext.current
    val volumes = remember { listSyncVolumes(context) }
    val sd = volumes.firstOrNull { it.removable }
    val internal = volumes.firstOrNull { !it.removable } ?: SyncVolume("primary", "Internal", Environment.getExternalStorageDirectory(), false)
    var label by remember { mutableStateOf("") }
    var path by remember { mutableStateOf(internal.path.path) }
    var mode by remember { mutableStateOf(SyncthingFolders.typeFlag(send, receive)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) resolveDocumentTree(context, uri)?.let { path = it.path }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { Text(stringResource(if (receive && !send) I18nR.string.telos_sync_receive_remote else I18nR.string.telos_sync_share_local)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(stringResource(I18nR.string.telos_sync_folder_label), label) { label = it }
                TelosCyberSectionLabel(stringResource(I18nR.string.telos_sync_pick_storage))
                Strip {
                    TelosTechPill(stringResource(I18nR.string.telos_sync_entire_internal), path == internal.path.path, { path = internal.path.path })
                    if (sd != null) TelosTechPill(stringResource(I18nR.string.telos_sync_entire_sd), path == sd.path.path, { path = sd.path.path })
                    else Text(stringResource(I18nR.string.telos_sync_sd_missing), style = MaterialTheme.typography.bodySmall)
                }
                volumes.filter { it.path.path != path }.forEach { volume ->
                    TelosTechPill(volume.label, false, { path = volume.path.path })
                }
                OutlinedButton({ picker.launch(null) }) { Text(stringResource(I18nR.string.hc_browse)) }
                Text(path, style = MaterialTheme.typography.bodySmall)
                Strip {
                    TelosTechPill(stringResource(I18nR.string.telos_sync_folder_send), mode == "sendonly", { mode = "sendonly" })
                    TelosTechPill(stringResource(I18nR.string.telos_sync_folder_receive), mode == "receiveonly", { mode = "receiveonly" })
                    TelosTechPill(stringResource(I18nR.string.telos_sync_folder_both), mode == "sendreceive", { mode = "sendreceive" })
                }
            }
        },
        confirmButton = {
            TextButton({ save(label.ifBlank { FileName(path) }, path, mode) }, enabled = path.isNotBlank()) {
                Text(stringResource(I18nR.string.hc_save))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}

private fun FileName(path: String) = java.io.File(path).name.ifBlank { "folder" }
