package de.mm20.launcher2.ui.settings.backup

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import de.mm20.launcher2.backup.BackupManager
import de.mm20.launcher2.backup.FullSnapshotGroup
import de.mm20.launcher2.backup.FullSnapshotInfo
import de.mm20.launcher2.backup.SnapshotDocumentFolder
import de.mm20.launcher2.backup.SnapshotSchedule
import de.mm20.launcher2.backup.SnapshotScheduleConfig
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.security.SecretString
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.util.UUID

internal enum class SnapshotMode(@StringRes val title: Int) {
    Export(I18nR.string.backup_create),
    Import(I18nR.string.preference_restore),
    Schedule(I18nR.string.snapshot_schedule),
}

private val snapshotGroupsSaver = listSaver<Set<FullSnapshotGroup>, String>(
    save = { groups -> groups.map { it.key } },
    restore = { keys -> FullSnapshotGroup.entries.filter { it.key in keys }.toSet() },
)

@Composable
internal fun FullSnapshotDialog(mode: SnapshotMode, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val manager: BackupManager = koinInject()
    val schedule: SnapshotSchedule = koinInject()
    val scope = rememberCoroutineScope()
    val importing = mode == SnapshotMode.Import
    val scheduling = mode == SnapshotMode.Schedule
    val allGroups = remember { FullSnapshotGroup.entries.toSet() }
    var selected by rememberSaveable(mode, stateSaver = snapshotGroupsSaver) { mutableStateOf(allGroups) }
    var intervalDays by rememberSaveable(mode) { mutableStateOf("1") }
    var retention by rememberSaveable(mode) { mutableStateOf("5") }
    var scheduleDraftLoaded by rememberSaveable(mode) { mutableStateOf(false) }
    var scheduled by remember { mutableStateOf<SnapshotScheduleConfig?>(null) }
    var scheduleLoaded by remember { mutableStateOf(!scheduling) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<(() -> InputStream)?>(null) }
    var verified by remember { mutableStateOf<FullSnapshotInfo?>(null) }
    var verifiedSecret by remember { mutableStateOf<SecretString?>(null) }
    var showRemote by remember { mutableStateOf(false) }
    var pendingFolderRequest by rememberSaveable(mode) { mutableStateOf(false) }
    var folderRequestedInThisComposition by remember(mode) { mutableStateOf(false) }
    var selectedFolder by rememberSaveable(mode) { mutableStateOf<Uri?>(null) }
    // INVARIANT: Recreation or a failed write must not turn an encrypted draft into plaintext.
    var requiresPassphrase by rememberSaveable(mode) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var complete by rememberSaveable(mode) { mutableStateOf<Int?>(null) }

    LaunchedEffect(scheduling) {
        if (scheduling) {
            try {
                scheduled = withContext(Dispatchers.IO) { schedule.current() }
                if (!scheduleDraftLoaded) {
                    scheduled?.let {
                        selected = it.groups
                        intervalDays = (it.intervalHours / 24).coerceAtLeast(1).toString()
                        retention = it.retention.toString()
                    }
                    scheduleDraftLoaded = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                scheduleLoaded = true
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { verifiedSecret?.close() }
    }

    fun clearPassword(): SecretString? {
        val secret = password.takeIf { it.isNotEmpty() }?.toCharArray()?.let { chars ->
            try {
                SecretString(chars)
            } finally {
                chars.fill('\u0000')
            }
        }
        password = ""
        confirmation = ""
        return secret
    }

    fun runOperation(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }

    fun export(publish: suspend (File) -> Unit) {
        runOperation {
            val secret = clearPassword()
            try {
                manager.createSnapshot(selected, secret) { publish(it) }
                complete = I18nR.string.backup_complete
            } finally {
                secret?.close()
            }
        }
    }

    fun configureSchedule(location: Uri, persistDocumentGrant: Boolean) {
        runOperation {
            val secret = clearPassword()
            try {
                if (persistDocumentGrant) {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.takePersistableUriPermission(
                            location,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }
                }
                val config = SnapshotScheduleConfig(
                    treeUri = location.toString(),
                    groups = selected,
                    intervalHours = intervalDays.toLong() * 24,
                    retention = retention.toInt(),
                )
                schedule.configure(config, secret)
                scheduled = config
                complete = I18nR.string.snapshot_schedule_saved
            } finally {
                secret?.close()
            }
        }
    }

    fun chooseSource(open: () -> InputStream) {
        verifiedSecret?.close()
        verifiedSecret = null
        verified = null
        failed = false
        source = open
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) chooseSource { checkNotNull(context.contentResolver.openInputStream(uri)) }
    }
    val matchingPassword = password == confirmation && (!requiresPassphrase || password.isNotEmpty())
    val validSchedule = !scheduling || (intervalDays.toIntOrNull() in 1..30 && retention.toIntOrNull() in 1..100)
    val canWrite = selected.isNotEmpty() && matchingPassword && validSchedule && scheduleLoaded

    fun writeToFolder(folder: Uri) {
        requiresPassphrase = password.isNotEmpty()
        if (scheduling) {
            configureSchedule(folder, persistDocumentGrant = true)
        } else {
            export { file -> SnapshotDocumentFolder(context, folder).publish(file, snapshotFilename()) }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        val useFolder = pendingFolderRequest && folder != null
        val canContinue = folderRequestedInThisComposition && canWrite
        pendingFolderRequest = false
        folderRequestedInThisComposition = false
        if (useFolder && folder != null) {
            selectedFolder = folder
            // After recreation, let the user review the restored draft and re-enter any passphrase.
            if (canContinue) writeToFolder(folder)
        }
    }

    if (showRemote) {
        SnapshotFilesPicker(pickFolder = !importing, onDismiss = { showRemote = false }) { path ->
            showRemote = false
            if (!importing) {
                requiresPassphrase = password.isNotEmpty()
                selectedFolder = null
            }
            when {
                importing -> chooseSource { path.open(context) }
                scheduling -> configureSchedule(path.toScheduleUri(), persistDocumentGrant = false)
                else -> export { file -> path.publish(context, file, snapshotFilename()) }
            }
        }
        return
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !busy,
            dismissOnClickOutside = !busy,
            securePolicy = SecureFlagPolicy.SecureOn,
        ),
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(mode.title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val completed = complete
                val open = source
                val info = verified
                when {
                    busy || !scheduleLoaded -> CircularProgressIndicator()
                    completed != null -> Text(stringResource(completed))
                    importing && open == null -> {
                        TextButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                            Text(stringResource(I18nR.string.snapshot_saf_import))
                        }
                        TextButton(onClick = { showRemote = true }) {
                            Text(stringResource(I18nR.string.snapshot_import_remote))
                        }
                    }
                    importing && info == null && open != null -> {
                        SnapshotPassphraseField(password, { password = it }, I18nR.string.hc_backup_password)
                        TextButton(onClick = {
                            runOperation {
                                val secret = clearPassword()
                                try {
                                    val snapshot = manager.inspectSnapshot(secret) { open() }
                                    selected = snapshot.groups
                                    verified = snapshot
                                    verifiedSecret = secret
                                } finally {
                                    if (verifiedSecret !== secret) secret?.close()
                                }
                            }
                        }) { Text(stringResource(I18nR.string.snapshot_inspect)) }
                    }
                    else -> {
                        if (importing) Text(stringResource(I18nR.string.snapshot_restore_confirm))
                        SnapshotGroups(info?.groups ?: allGroups, selected) { group ->
                            selected = if (group in selected) selected - group else selected + group
                        }
                        if (!importing) {
                            Text(stringResource(I18nR.string.snapshot_privacy), style = MaterialTheme.typography.bodySmall)
                            SnapshotPassphraseField(password, { password = it }, I18nR.string.hc_backup_password)
                            if (requiresPassphrase || password.isNotEmpty() || confirmation.isNotEmpty()) {
                                SnapshotPassphraseField(confirmation, { confirmation = it }, I18nR.string.snapshot_confirm_passphrase)
                            } else {
                                Text(stringResource(I18nR.string.snapshot_unencrypted), style = MaterialTheme.typography.bodySmall)
                            }
                            if (scheduling) {
                                ScheduleFields(intervalDays, { intervalDays = it }, retention, { retention = it })
                                Text(stringResource(I18nR.string.snapshot_schedule_encrypted), style = MaterialTheme.typography.bodySmall)
                                if (scheduled != null) TextButton(onClick = {
                                    runOperation {
                                        schedule.cancel()
                                        scheduled = null
                                        complete = I18nR.string.preference_value_disabled
                                    }
                                }) { Text(stringResource(I18nR.string.snapshot_schedule_disable)) }
                            }
                        }
                    }
                }
                if (failed) Text(stringResource(I18nR.string.snapshot_failed), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            val open = source
            if (!busy && complete == null) {
                when {
                    importing && verified != null && open != null -> TextButton(
                        enabled = selected.isNotEmpty(),
                        onClick = {
                            runOperation {
                                val secret = verifiedSecret
                                verifiedSecret = null
                                verified = null
                                try {
                                    manager.restoreSnapshot(selected, secret) { open() }
                                    complete = I18nR.string.restore_complete
                                } finally {
                                    secret?.close()
                                }
                            }
                        },
                    ) { Text(stringResource(I18nR.string.preference_restore)) }
                    !importing -> Column {
                        selectedFolder?.let { folder ->
                            TextButton(enabled = canWrite && !pendingFolderRequest, onClick = { writeToFolder(folder) }) {
                                Text(stringResource(mode.title))
                            }
                        }
                        TextButton(enabled = canWrite && !pendingFolderRequest, onClick = {
                            requiresPassphrase = password.isNotEmpty()
                            pendingFolderRequest = true
                            folderRequestedInThisComposition = true
                            folderLauncher.launch(null)
                        }) { Text(stringResource(I18nR.string.snapshot_saf_export)) }
                        TextButton(enabled = canWrite && !pendingFolderRequest, onClick = { showRemote = true }) {
                            Text(stringResource(I18nR.string.snapshot_export_remote))
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(stringResource(if (complete == null) I18nR.string.hc_cancel else I18nR.string.close))
            }
        },
    )
}

@Composable
private fun SnapshotPassphraseField(value: String, onChange: (String) -> Unit, @StringRes label: Int) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(1024)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(stringResource(label)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}

@Composable
private fun SnapshotGroups(
    groups: Set<FullSnapshotGroup>,
    selected: Set<FullSnapshotGroup>,
    toggle: (FullSnapshotGroup) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .telosTechCard(backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (group in FullSnapshotGroup.entries.filter { it in groups }) {
            val label = when (group) {
                FullSnapshotGroup.Launcher -> I18nR.string.backup_group_launcher
                FullSnapshotGroup.Freeze -> I18nR.string.snapshot_freeze
                FullSnapshotGroup.Network -> I18nR.string.snapshot_network
                FullSnapshotGroup.Store -> I18nR.string.snapshot_store
                FullSnapshotGroup.Notes -> I18nR.string.backup_group_notes
            }
            val checked = group in selected
            Preference(
                title = stringResource(label),
                onClick = { toggle(group) },
                controls = { Checkbox(checked, onCheckedChange = null) },
                toggleValue = checked,
                toggleRole = Role.Checkbox,
            )
        }
    }
}

@Composable
private fun ScheduleFields(days: String, onDays: (String) -> Unit, keep: String, onKeep: (String) -> Unit) {
    OutlinedTextField(
        days, { onDays(it.filter(Char::isDigit).take(2)) },
        singleLine = true, label = { Text(stringResource(I18nR.string.snapshot_schedule_interval)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = days.toIntOrNull() !in 1..30,
    )
    OutlinedTextField(
        keep, { onKeep(it.filter(Char::isDigit).take(3)) },
        singleLine = true, label = { Text(stringResource(I18nR.string.snapshot_schedule_retention)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = keep.toIntOrNull() !in 1..100,
    )
}

internal fun snapshotFilename(): String =
    "telos-${Instant.now().toString().replace(':', '-')}-${UUID.randomUUID()}.telosbak"
