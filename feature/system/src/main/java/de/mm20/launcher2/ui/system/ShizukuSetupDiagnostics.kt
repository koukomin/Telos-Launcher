package de.mm20.launcher2.ui.system

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.freeze.ShizukuBootManager
import de.mm20.launcher2.freeze.ShizukuSystemStatus
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Canonical System > Shizuku setup checklist and explicit permission actions. */
@Composable
internal fun ShizukuSetupDiagnosticsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<ShizukuSystemStatus?>(null) }
    var granting by remember { mutableStateOf(false) }
    suspend fun refreshStatus() {
        status = try {
            withContext(Dispatchers.IO) { ShizukuBootManager.checkSystemStatus(context) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    LaunchedEffect(context) { refreshStatus() }
    val adbCmd = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading {  Text(stringResource(I18nR.string.settings_shizuku_dialog_title))  } },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(I18nR.string.settings_shizuku_checklist), fontWeight = FontWeight.Bold)

                ChecklistItem(stringResource(I18nR.string.settings_shizuku_check_android11), status?.isAndroid11OrHigher == true)
                ChecklistItem(stringResource(I18nR.string.telos_shizuku_diag_builtin), status?.isShizukuInstalled == true || status?.isShizukuRunning == true)
                ChecklistItem(stringResource(I18nR.string.settings_shizuku_check_dev_opts), status?.isDeveloperOptionsEnabled == true)
                ChecklistItem(stringResource(I18nR.string.settings_shizuku_check_wifi), status?.isWifiConnected == true)
                ChecklistItem(stringResource(I18nR.string.settings_shizuku_check_write_secure), status?.hasWriteSecureSettings == true)
                ChecklistItem(stringResource(I18nR.string.settings_shizuku_check_daemon), status?.let { it.isShizukuRunning && it.isShizukuAuthorized } == true)

                HorizontalDivider(Modifier.padding(vertical = 4.dp))

                Text(stringResource(I18nR.string.settings_shizuku_step1_title), fontWeight = FontWeight.Bold)
                Text(stringResource(I18nR.string.settings_shizuku_step1_desc), style = MaterialTheme.typography.bodySmall)

                Button(
                    onClick = {
                        // This remains an explicit user action, using the existing
                        // authorized Shizuku grant path. Opening diagnostics never grants.
                        if (!granting) {
                            granting = true
                            scope.launch {
                                try {
                                    val ok = ShizukuBootManager.trySelfGrantWriteSecureSettings(context)
                                    refreshStatus()
                                    Toast.makeText(
                                        context,
                                        if (ok) context.getString(I18nR.string.settings_shizuku_grant_ok)
                                        else context.getString(I18nR.string.settings_shizuku_grant_fail),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    refreshStatus()
                                    Toast.makeText(context, I18nR.string.settings_shizuku_grant_fail, Toast.LENGTH_SHORT).show()
                                } finally {
                                    granting = false
                                }
                            }
                        }
                    },
                    enabled = !granting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(I18nR.string.settings_shizuku_grant_retry))
                }

                HorizontalDivider(Modifier.padding(vertical = 4.dp))

                Text(stringResource(I18nR.string.settings_shizuku_step2_title), fontWeight = FontWeight.Bold)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Column(Modifier.padding(10.dp)) {
                        Text(adbCmd, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText(context.getString(I18nR.string.settings_shizuku_copy_adb), adbCmd))
                                Toast.makeText(context, context.getString(I18nR.string.settings_shizuku_adb_copied), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(stringResource(I18nR.string.settings_shizuku_copy_adb))
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 4.dp))

                Text(stringResource(I18nR.string.settings_shizuku_step3_title), fontWeight = FontWeight.Bold)
                Text(stringResource(I18nR.string.settings_shizuku_step3_boot), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(I18nR.string.settings_shizuku_step3_adb_timeout), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(I18nR.string.settings_shizuku_step3_battery), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(I18nR.string.hc_close))
            }
        }
    )
}

@Composable
private fun ChecklistItem(label: String, passed: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        androidx.compose.material3.Icon(
            painter = androidx.compose.ui.res.painterResource(
                if (passed) BaseR.drawable.check_24px else BaseR.drawable.close_24px
            ),
            contentDescription = null,
            tint = if (passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
