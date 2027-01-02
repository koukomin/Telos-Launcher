package de.mm20.launcher2.ui.media.stremio

import de.mm20.launcher2.ui.component.virtualAppPopup
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.stremio.StremioLibrary
import de.mm20.launcher2.comms.stremio.UnsupportedStremioBackupIdentifier
import de.mm20.launcher2.i18n.R as I18nR
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
fun StremioBackupDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val library: StremioLibrary = koinInject()
    val jobs = rememberCoroutineScope()
    var target by remember { mutableStateOf<StremioLibrary.BackupScope?>(null) }
    var incoming by remember { mutableStateOf<ByteArray?>(null) }
    var outgoingToken by rememberSaveable { mutableStateOf<String?>(null) }
    var incomingToken by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<StremioLibrary.RestorePreview?>(null) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }

    fun close() {
        incomingToken?.let { BackupCache.remove(context, it) }
        outgoingToken?.let { BackupCache.remove(context, it) }
        onDismiss()
    }

    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        status = null
        jobs.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: UnsupportedStremioBackupIdentifier) { status = I18nR.string.stremio_backup_unsupported_id }
            catch (_: javax.crypto.AEADBadTagException) { status = I18nR.string.snapshot_failed }
            catch (_: Exception) { status = I18nR.string.hc_failed_try_again }
            finally { busy = false }
        }
    }

    LaunchedEffect(library) {
        try {
            val current = library.backupScope()
            if (selectedKey == null) selectedKey = current.recoveryKey
            check(selectedKey == current.recoveryKey)
            target = current
            incomingToken?.let { token ->
                val bytes = withContext(Dispatchers.IO) { BackupCache.read(context, token, library.maximumBackupBytes) }
                incoming = bytes
                if (!library.backupNeedsPassword(bytes)) preview = library.previewBackup(current, bytes, charArrayOf())
            }
        }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { status = I18nR.string.hc_failed_try_again }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val token = outgoingToken
        if (uri != null && token != null) run {
            check(library.backupScope().recoveryKey == selectedKey)
            val bytes = withContext(Dispatchers.IO) { BackupCache.read(context, token, library.maximumBackupBytes) }
            withContext(Dispatchers.IO) {
                checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                BackupCache.remove(context, token)
            }
            outgoingToken = null
            status = I18nR.string.backup_complete
        } else if (uri == null && token != null) {
            BackupCache.remove(context, token)
            outgoingToken = null
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run {
            val current = library.backupScope()
            check(current.recoveryKey == selectedKey)
            val bytes = readBackup(context, uri, library.maximumBackupBytes)
            val token = withContext(Dispatchers.IO) { BackupCache.write(context, bytes, library.maximumBackupBytes) }
            incomingToken?.let { BackupCache.remove(context, it) }
            incomingToken = token
            incoming = bytes
            if (!library.backupNeedsPassword(bytes)) preview = library.previewBackup(current, bytes, charArrayOf())
        }
    }

    TelosDialog(
        scrollableBody = false,
        containerColor = virtualAppPopup(),
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(I18nR.string.preference_screen_backup)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val scope = target
                val ready = preview
                val bytes = incoming
                if (scope != null) Text(scope.profile ?: stringResource(I18nR.string.au22_stremio_profile_anonymous))
                when {
                    ready != null -> {
                        Text(stringResource(I18nR.string.pdft_preview), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(I18nR.string.au22_stremio_library) + ": " + ready.libraryCount)
                        Text(stringResource(I18nR.string.au22_stremio_history) + ": " + ready.historyCount)
                        if (scope?.signedIn == true) Text(stringResource(I18nR.string.au22_stremio_account_intro))
                        Button(enabled = !busy, onClick = { run {
                            library.importBackup(ready)
                            preview = null
                            incoming = null
                            incomingToken?.let { token -> withContext(Dispatchers.IO) { BackupCache.remove(context, token) } }
                            incomingToken = null
                            status = I18nR.string.restore_complete
                        } }) { Text(stringResource(I18nR.string.hc_restore_backup) + " · " + stringResource(I18nR.string.pdft_tool_merge)) }
                    }
                    scope != null -> {
                        OutlinedTextField(
                            value = password, onValueChange = { if (it.length <= 256) password = it },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true,
                            label = { Text(stringResource(I18nR.string.hc_backup_password)) }, enabled = !busy,
                        )
                        if (bytes == null) OutlinedTextField(
                            value = confirmation, onValueChange = { if (it.length <= 256) confirmation = it },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true,
                            label = { Text(stringResource(I18nR.string.pdft_password_confirm)) }, enabled = !busy,
                        )
                        Button(enabled = !busy && password.isNotBlank() && (bytes != null || password == confirmation), onClick = {
                            val secret = password.toCharArray()
                            password = ""
                            confirmation = ""
                            run {
                                try {
                                    if (bytes != null) {
                                        preview = library.previewBackup(scope, bytes, secret)
                                    } else {
                                        val encrypted = library.exportEncryptedBackup(scope, secret)
                                        outgoingToken = withContext(Dispatchers.IO) { BackupCache.write(context, encrypted, library.maximumBackupBytes) }
                                        export.launch("telos-stremio.tsb")
                                    }
                                } finally { secret.fill('\u0000') }
                            }
                        }) { Text(stringResource(if (bytes != null) I18nR.string.pdft_preview else I18nR.string.hc_encrypted_backup)) }
                        if (bytes == null) TextButton(enabled = !busy, onClick = {
                            password = ""
                            confirmation = ""
                            restore.launch(arrayOf("application/octet-stream", "application/json", "text/plain"))
                        }) { Text(stringResource(I18nR.string.hc_restore_backup)) }
                    }
                }
                if (busy || (scope == null && status == null)) LinearProgressIndicator(Modifier.fillMaxWidth())
                status?.let { Text(stringResource(it)) }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = ::close) { Text(stringResource(I18nR.string.hc_close)) } },
    )
}

private suspend fun readBackup(context: Context, uri: Uri, maxBytes: Int): ByteArray = withContext(Dispatchers.IO) {
    checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            check(count <= maxBytes - out.size())
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    }
}

/** Only short-lived, app-private picker state is persisted; passphrases are never stored. */
private object BackupCache {
    private fun dir(context: Context) = File(context.cacheDir, "stremio-picker").apply { mkdirs() }
    private fun file(context: Context, token: String): File {
        require(UUID.fromString(token).toString() == token)
        return File(dir(context), "$token.dat")
    }
    fun write(context: Context, bytes: ByteArray, maxBytes: Int): String {
        require(bytes.size <= maxBytes)
        val folder = dir(context)
        val expiry = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        folder.listFiles()?.sortedByDescending { it.lastModified() }?.forEachIndexed { index, old ->
            if (index >= 8 || old.lastModified() < expiry) old.delete()
        }
        val token = UUID.randomUUID().toString()
        val atomic = AtomicFile(file(context, token))
        val out = atomic.startWrite()
        try { out.write(bytes); atomic.finishWrite(out) } catch (error: Throwable) { atomic.failWrite(out); throw error }
        return token
    }
    fun read(context: Context, token: String, maxBytes: Int): ByteArray {
        val path = file(context, token)
        require(path.isFile && path.length() <= maxBytes)
        if (path.lastModified() < System.currentTimeMillis() - 24L * 60 * 60 * 1000) {
            path.delete()
            error("Backup picker state expired")
        }
        return AtomicFile(path).readFully()
    }
    fun remove(context: Context, token: String) { runCatching { file(context, token).delete() } }
}
