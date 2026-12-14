package de.mm20.launcher2.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.backup.AutoSnapshotManager
import de.mm20.launcher2.ui.common.RestoreBackupSheet
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoBackupSetupSheet(
    onDismiss: () -> Unit,
    autoSnapshotManager: AutoSnapshotManager = koinInject(),
) {
    val context = LocalContext.current
    var selectedTreeUri by rememberSaveable { mutableStateOf<Uri?>(autoSnapshotManager.treeUri) }
    var restoreUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var withPassword by rememberSaveable { mutableStateOf(autoSnapshotManager.isAutoBackupPasswordProtected) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            selectedTreeUri = uri
            errorMessage = null
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreUri = uri
    }

    if (restoreUri != null) {
        RestoreBackupSheet(uri = restoreUri, onDismissRequest = { restoreUri = null })
        return
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TelosCyberHeading {
                Text(
                    stringResource(I18nR.string.auto_backup_setup_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                stringResource(I18nR.string.auto_backup_setup_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(
                onClick = { restoreLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(stringResource(I18nR.string.preference_restore))
            }

            // Step 1: SAF Folder Picker
            OutlinedButton(
                onClick = { safLauncher.launch(null) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(painterResource(BaseR.drawable.folder_24px), contentDescription = null, tint = TelosCyber.NeonCyan)
                Spacer(Modifier.width(8.dp))
                Text(
                    selectedTreeUri?.lastPathSegment ?: stringResource(I18nR.string.auto_backup_configure_folder),
                    fontWeight = FontWeight.SemiBold
                )
            }

            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    false to I18nR.string.snapshot_unencrypted,
                    true to I18nR.string.auto_backup_mode_password,
                ).forEach { (protected, label) ->
                    val selected = withPassword == protected
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected, role = Role.RadioButton) { withPassword = protected },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (withPassword) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; errorMessage = null },
                        label = { Text(stringResource(I18nR.string.hc_backup_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; errorMessage = null },
                        label = { Text(stringResource(I18nR.string.auto_backup_confirm_password_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            errorMessage?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        autoSnapshotManager.configureAutoBackup(treeUri = null)
                        onDismiss()
                    },
                ) {
                    Text(stringResource(I18nR.string.auto_backup_disable))
                }

                Button(
                    enabled = selectedTreeUri != null,
                    onClick = {
                        if (withPassword && (password.isBlank() || password != confirmPassword)) {
                            errorMessage = context.getString(I18nR.string.auto_backup_passwords_mismatch)
                            return@Button
                        }
                        val configured = autoSnapshotManager.configureAutoBackup(
                            treeUri = selectedTreeUri,
                            password = if (withPassword) password else null
                        )
                        if (configured) onDismiss()
                        else errorMessage = context.getString(I18nR.string.snapshot_failed)
                    },
                ) {
                    Text(stringResource(I18nR.string.auto_backup_enable))
                }
            }
        }
    }
}
