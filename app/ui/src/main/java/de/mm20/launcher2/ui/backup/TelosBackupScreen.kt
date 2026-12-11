package de.mm20.launcher2.ui.backup

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.settings.backup.BackupSettingsScreen
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object BackupRoute : NavKey

@Composable
fun TelosBackupScreen() {
    BackupSettingsScreen(header = { AutoSnapshotCard() })
}

@Composable
private fun AutoSnapshotCard() {
    val context = LocalContext.current
    // Auto-Snapshot / Auto-Backup Status Card
    val autoSnapshotManager = koinInject<de.mm20.launcher2.backup.AutoSnapshotManager>()
    var ready by remember { mutableStateOf(autoSnapshotManager.restoreEvaluated) }
    LaunchedEffect(autoSnapshotManager) {
        // Opening this screen must never restore or replace launcher data.
        autoSnapshotManager.evaluateAndAutoRestore(isFreshInstall = false) { null }
        ready = true
    }
    var showSetupSheet by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    val isEnabled = autoSnapshotManager.autoBackupEnabled
    val lastTime = autoSnapshotManager.lastBackupTime

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .telosTechSurface(borderColor = if (isEnabled) TelosCyber.NeonGreen else TelosCyber.NeonCyan, shape = RoundedCornerShape(12.dp))
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(I18nR.string.preference_backup),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isEnabled) {
                        if (lastTime > 0) {
                            val time = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(lastTime))
                            "${stringResource(I18nR.string.hc_backup_saved)} · $time"
                        } else {
                            stringResource(I18nR.string.net_hub_state_on)
                        }
                    } else {
                        stringResource(I18nR.string.preference_value_disabled)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isEnabled) TelosCyber.NeonGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = isEnabled,
                    enabled = ready && !restoring,
                onCheckedChange = { showSetupSheet = true }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { showSetupSheet = true },
                enabled = ready && !restoring,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(I18nR.string.dl_folder_choose))
            }
            val scope = rememberCoroutineScope()
            var showPasswordDialog by remember { mutableStateOf(false) }
            var pendingPasswordCont by remember { mutableStateOf<((String?) -> Unit)?>(null) }
            var passInput by remember { mutableStateOf("") }

            Button(
                enabled = ready && !restoring,
                onClick = {
                    restoring = true
                    scope.launch {
                        try {
                            val restored = autoSnapshotManager.restoreLatestAutoSnapshot {
                                withContext(Dispatchers.Main.immediate) {
                                    suspendCancellableCoroutine { cont ->
                                        passInput = ""
                                        pendingPasswordCont = { pass -> cont.resume(pass) }
                                        showPasswordDialog = true
                                    }
                                }
                            }
                            val message = if (restored) I18nR.string.au3_commsfreeze_backup_restored
                            else I18nR.string.snapshot_failed
                            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                        } finally {
                            pendingPasswordCont = null
                            passInput = ""
                            showPasswordDialog = false
                            restoring = false
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(I18nR.string.hc_restore_backup))
            }

            if (showPasswordDialog) {
                AlertDialog(
                    onDismissRequest = {
                        showPasswordDialog = false
                        pendingPasswordCont?.invoke(null)
                        pendingPasswordCont = null
                    },
                    containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
                    title = { Text(stringResource(I18nR.string.hc_backup_password)) },
                    text = {
                        OutlinedTextField(
                            value = passInput,
                            onValueChange = { passInput = it },
                            label = { Text(stringResource(I18nR.string.hc_backup_password)) },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                        )
                    },
                    confirmButton = {
                        Button(onClick = {
                            showPasswordDialog = false
                            pendingPasswordCont?.invoke(passInput)
                            pendingPasswordCont = null
                        }) {
                            Text(stringResource(I18nR.string.hc_done))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            showPasswordDialog = false
                            pendingPasswordCont?.invoke(null)
                            pendingPasswordCont = null
                        }) {
                            Text(stringResource(I18nR.string.hc_cancel))
                        }
                    }
                )
            }
        }
    }

    if (showSetupSheet) {
        AutoBackupSetupSheet(onDismiss = { showSetupSheet = false })
    }
}
