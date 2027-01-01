package de.mm20.launcher2.ui.comms
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.ui.res.stringResource
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.ContextCompat
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.comms.sms.ScheduledSmsStore
import de.mm20.launcher2.comms.sms.SmsSims
import de.mm20.launcher2.comms.sms.EncryptedSms
import de.mm20.launcher2.preferences.comms.CommsSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import kotlinx.serialization.Serializable
import java.util.Calendar
import java.util.Date

@Serializable
data object ScheduledSmsRoute : NavKey

@Composable
fun ScheduledSmsScreen() {
    val context = LocalContext.current
    val settings: CommsSettings = koinInject()
    val encryptionEnabled by settings.smsE2eEnabled.collectAsStateWithLifecycle(initialValue = null)
    var items by remember { mutableStateOf(ScheduledSmsStore.list(context)) }
    var number by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    val fmt = remember {
        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
    }
    var pendingCancel by remember { mutableStateOf<de.mm20.launcher2.comms.sms.ScheduledSms?>(null) }
    var exact by remember { mutableStateOf(ScheduledSmsStore.canScheduleExact(context)) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        exact = ScheduledSmsStore.canScheduleExact(context)
        // Messages sent while this screen was away must not linger as still scheduled.
        items = ScheduledSmsStore.list(context)
    }
    var smsGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED)
    }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { smsGranted = it }
    val sims = remember { SmsSims.active(context) }
    var simId by remember { mutableStateOf(-1) }
    var simChosenManually by remember { mutableStateOf(false) }
    // preselect the SIM used last for this number (or the system default), but never
    // override a SIM the user picked by hand while they keep typing the number
    androidx.compose.runtime.LaunchedEffect(number, sims) {
        if (sims.size >= 2 && !simChosenManually) {
            simId = SmsSims.preselected(context, number.trim(), sims)?.subId ?: sims.first().subId
        }
    }
    val canSave = number.isNotBlank() && body.isNotBlank() && encryptionEnabled != null
    PreferenceScreen(title = { Text(stringResource(I18nR.string.hc_scheduled_sms)) }) {
        if (!smsGranted) {
            item {
                ListItem(
                    trailingContent = {
                        TextButton(onClick = { smsLauncher.launch(Manifest.permission.SEND_SMS) }) { Text(stringResource(I18nR.string.hc_allow)) }
                    },
                ) { Text(stringResource(I18nR.string.au_messages_scheduled_permission)) }
            }
        }
        if (!exact) {
            item {
                ListItem(
                    supportingContent = { Text(stringResource(I18nR.string.hf_sms_exact_alarm_hint)) },
                    trailingContent = {
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        android.net.Uri.parse("package:${context.packageName}"),
                                    )
                                )
                            }
                        }) { Text(stringResource(I18nR.string.hc_allow)) }
                    },
                ) { Text(stringResource(I18nR.string.hc_exact_time)) }
            }
        }
        item {
            OutlinedTextField(
                value = number,
                onValueChange = { number = it },
                label = { Text(stringResource(I18nR.string.hc_number)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        item {
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text(stringResource(I18nR.string.hc_message)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (sims.size >= 2) item {
            SimChooser(sims, simId, { simId = it; simChosenManually = true }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!canSave) Text(
                stringResource(I18nR.string.au_messages_scheduled_fill_fields),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(enabled = canSave, onClick = {
                val cal = Calendar.getInstance().apply { add(Calendar.MINUTE, 5) }
                DatePickerDialog(
                    context,
                    { _, y, m, d ->
                        cal.set(Calendar.YEAR, y)
                        cal.set(Calendar.MONTH, m)
                        cal.set(Calendar.DAY_OF_MONTH, d)
                        TimePickerDialog(
                            context,
                            { _, h, min ->
                                cal.set(Calendar.HOUR_OF_DAY, h)
                                cal.set(Calendar.MINUTE, min)
                                cal.set(Calendar.SECOND, 0)
                                cal.set(Calendar.MILLISECOND, 0)
                                if (cal.timeInMillis <= System.currentTimeMillis()) {
                                    Toast.makeText(context, I18nR.string.au_messages_scheduled_past, Toast.LENGTH_SHORT).show()
                                } else if (canSave) {
                                    val sub = if (sims.size >= 2) simId else -1
                                    if (sub >= 0) SmsSims.remember(context, number.trim(), sub)
                                    ScheduledSmsStore.add(context, number.trim(), body, cal.timeInMillis, sub, requireEncryption = encryptionEnabled == true && EncryptedSms.hasPeer(context, number.trim()))
                                    items = ScheduledSmsStore.list(context)
                                    number = ""
                                    body = ""
                                    simChosenManually = false""
                                    Toast.makeText(context, I18nR.string.au_messages_scheduled_saved, Toast.LENGTH_SHORT).show()
                                }
                            },
                            cal.get(Calendar.HOUR_OF_DAY),
                            cal.get(Calendar.MINUTE),
                            android.text.format.DateFormat.is24HourFormat(context),
                        ).show()
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH),
                ).show()
            }) { Text(stringResource(I18nR.string.hc_pick_time_and_save)) }
            }
        }
        if (items.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    Text(stringResource(I18nR.string.au_messages_scheduled_empty_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(I18nR.string.au_messages_scheduled_empty_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items.forEach { sms ->
            item {
                ListItem(
                    supportingContent = {
                        val simLabel = sims.firstOrNull { it.subId == sms.subId }?.label
                        Text(
                            "${fmt.format(Date(sms.atEpochMs))}${if (simLabel != null) " · $simLabel" else ""} · ${sms.body}",
                            maxLines = 3,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        TextButton(onClick = { pendingCancel = sms }) {
                            Text(stringResource(I18nR.string.hc_cancel))
                        }
                    },
                ) { Text(sms.number) }
            }
        }
    }
    pendingCancel?.let { sms ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingCancel = null },
            containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
            title = { de.mm20.launcher2.ui.component.TelosCyberHeading { Text(stringResource(I18nR.string.messages_cancel_scheduled)) } },
            text = { Text(sms.body, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(onClick = {
                    ScheduledSmsStore.remove(context, sms.id)
                    items = ScheduledSmsStore.list(context)
                    pendingCancel = null
                }) { Text(stringResource(I18nR.string.hc_cancel)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingCancel = null }) { Text(stringResource(I18nR.string.hc_back)) }
            },
        )
    }
}
