package de.mm20.launcher2.ui.media.stremio

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

@Composable
internal fun StremioBackupDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val library: StremioLibrary = koinInject()
    val jobs = rememberCoroutineScope()
    var target by remember { mutableStateOf<StremioLibrary.BackupScope?>(null) }
    var incoming by remember { mutableStateOf<ByteArray?>(null) }
    var outgoing by remember { mutableStateOf<ByteArray?>(null) }
    var preview by remember { mutableStateOf<StremioLibrary.RestorePreview?>(null) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }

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
        try { target = library.backupScope() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { status = I18nR.string.hc_failed_try_again }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = outgoing
        outgoing = null
        if (uri != null && bytes != null) run {
            check(library.backupScope() == target)
            withContext(Dispatchers.IO) {
                checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            }
            status = I18nR.string.backup_complete
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val scope = target
        if (uri != null && scope != null) run {
            val bytes = readBackup(context, uri, library.maximumBackupBytes)
            if (library.backupNeedsPassword(bytes)) incoming = bytes
            else preview = library.previewBackup(scope, bytes, charArrayOf())
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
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
                                        incoming = null
                                    } else {
                                        outgoing = library.exportEncryptedBackup(scope, secret)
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
        confirmButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(I18nR.string.hc_close)) } },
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
