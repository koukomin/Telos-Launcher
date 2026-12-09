package de.mm20.launcher2.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import de.mm20.launcher2.backup.AutoSnapshotManager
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
    var selectedTreeUri by remember { mutableStateOf<Uri?>(autoSnapshotManager.treeUri) }
    var withPassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            selectedTreeUri = uri
            errorMessage = null
        }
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

            // Step 2: Protection Mode
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = !withPassword,
                        onClick = { withPassword = false }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(I18nR.string.auto_backup_mode_no_password),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = withPassword,
                        onClick = { withPassword = true }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(I18nR.string.auto_backup_mode_password),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            if (withPassword) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; errorMessage = null },
                        label = { Text(stringResource(I18nR.string.auto_backup_password_label)) },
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        autoSnapshotManager.setExplicitlyDisabled(true)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(I18nR.string.auto_backup_disable))
                }

                val scope = rememberCoroutineScope()
                Button(
                    enabled = selectedTreeUri != null,
                    onClick = {
                        if (withPassword && password != confirmPassword) {
                            errorMessage = context.getString(I18nR.string.auto_backup_passwords_mismatch)
                            return@Button
                        }
                        scope.launch {
                            val uri = selectedTreeUri!!
                            if (autoSnapshotManager.hasSnapshotInTree(uri)) {
                                val restored = autoSnapshotManager.restoreFromSafTree(uri) {
                                    if (withPassword) password else null
                                }
                                if (restored) {
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(I18nR.string.auto_backup_restored_toast),
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                            autoSnapshotManager.configureAutoBackup(
                                treeUri = uri,
                                password = if (withPassword) password else null
                            )
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(I18nR.string.auto_backup_enable))
                }
            }
        }
    }
}
