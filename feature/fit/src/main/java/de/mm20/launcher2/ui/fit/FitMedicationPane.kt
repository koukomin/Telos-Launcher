package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitHealthState
import de.mm20.launcher2.services.health.FitConnection
import de.mm20.launcher2.services.health.FitMedicalAccess

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitMedicationPane(
    items: List<MedicationItem>,
    history: List<FitMedEvent>,
    supplements: List<LoggedMeal>,
    health: FitHealthState,
    onRequestMedical: () -> Unit,
    onRefresh: () -> Unit,
    onAddSupplement: () -> Unit,
    onSave: (MedicationItem) -> Unit,
    onRemove: (String) -> Unit,
    onToggle: (String) -> Unit,
    onSkip: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val day = FitDiary.today()
    var showHistory by rememberSaveable { mutableStateOf(false) }
    val editingItem = items.firstOrNull { it.id == editing }

    if (editing != null) {
        // The entry was removed while its editor was open: say so instead of
        // silently turning the editor into an "add medication" form.
        if (editing!!.isNotEmpty() && editingItem == null) {
            TelosDialog(
                onDismissRequest = { editing = null },
                containerColor = virtualAppPopup(),
                title = { Text(stringResource(I18nR.string.cfit_fit_med_not_found)) },
                text = { Text(stringResource(I18nR.string.cfit_fit_med_not_found_body)) },
                confirmButton = {
                    TextButton(onClick = { editing = null }) { Text(stringResource(I18nR.string.close)) }
                },
            )
            return
        }
        MedicationEditor(
            item = editingItem,
            onSave = { onSave(it); editing = null },
            onRemove = editingItem?.let { item -> { onRemove(item.id); editing = null } },
            onDismiss = { editing = null },
        )
        return
    }

    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(I18nR.string.fit_medication_title)) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilledTonalButton(onClick = { editing = "" }) { Text(stringResource(I18nR.string.fit_add_medication)) }
                        TextButton(onClick = onAddSupplement) { Text(stringResource(I18nR.string.fit_add_supplement)) }
                        TextButton(onClick = { showHistory = !showHistory }) { Text(stringResource(I18nR.string.fit_med_history)) }
                    }
                }
                if (items.isEmpty()) item {
                    Text(
                        stringResource(I18nR.string.cfit_fit_med_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(items, key = { "local:${it.id}" }) { item ->
                    Column {
                        val result = history.firstOrNull { it.medicationId == item.id && it.day == day }?.outcome
                        val taken = result == FitMedOutcome.Taken || (result == null && item.takenDay == day)
                        val skipped = result == FitMedOutcome.Skipped
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(taken, role = Role.Checkbox, onValueChange = { onToggle(item.id) }),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = taken, onCheckedChange = null)
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall)
                                val description = listOf(item.dosage, item.time).filter(String::isNotBlank).joinToString(" · ")
                                if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodySmall)
                                item.reminderMinute?.takeIf { it in 0..1439 }?.let { minute ->
                                    Text(stringResource(I18nR.string.fit_med_reminder) + " · " + reminderTime(minute),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        FlowRow {
                            TextButton(onClick = { onSkip(item.id, skipped) }) {
                                Text(stringResource(if (skipped) I18nR.string.action_undo else I18nR.string.skip))
                            }
                            if (skipped) Text(stringResource(I18nR.string.fit_med_skipped))
                            TextButton(onClick = { editing = item.id }) { Text(stringResource(I18nR.string.edit)) }
                        }
                        HorizontalDivider()
                    }
                }
                if (showHistory) {
                    item { Text(stringResource(I18nR.string.fit_med_history), style = MaterialTheme.typography.titleSmall) }
                    if (history.isEmpty()) item {
                        Text(
                            stringResource(I18nR.string.cfit_fit_med_history_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(history.sortedByDescending { it.day }
                        .mapIndexed { index, event -> index to event },
                        key = { "history:${it.second.medicationId}:${it.second.day}:${it.first}" }) { (_, event) ->
                        Text("${event.day} · ${event.name}")
                        Text(stringResource(if (event.outcome == FitMedOutcome.Taken) I18nR.string.fit_taken else I18nR.string.fit_med_skipped),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (supplements.isNotEmpty()) item {
                    Text(stringResource(I18nR.string.fit_supplements), style = MaterialTheme.typography.titleSmall)
                }
                items(supplements, key = { "diary:${it.id}" }) { meal ->
                    Text("${meal.name} · ${meal.dose.ifBlank { "${meal.grams} g" }}")
                }
                item {
                    HorizontalDivider()
                    Text(stringResource(I18nR.string.fit_source_health_connect), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(I18nR.string.fit_medical_read_only), style = MaterialTheme.typography.bodySmall)
                    when {
                        health.connection == FitConnection.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        health.medicalAccess == FitMedicalAccess.PermissionRequired -> {
                            FilledTonalButton(onClick = onRequestMedical) { Text(stringResource(I18nR.string.fit_source_grant)) }
                        }
                        health.medicalAccess == FitMedicalAccess.Unavailable -> Text(stringResource(I18nR.string.fit_medical_unavailable))
                        health.medicalAccess == FitMedicalAccess.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        health.medicalAccess == FitMedicalAccess.Error -> {
                            Text(stringResource(I18nR.string.fit_health_read_error))
                            TextButton(onClick = onRefresh) { Text(stringResource(I18nR.string.dl_retry)) }
                        }
                        health.medications.isEmpty() -> Text(stringResource(I18nR.string.fit_medical_empty))
                    }
                }
                items(health.medications) { record ->
                    Column {
                        Text(record.name, style = MaterialTheme.typography.titleSmall)
                        record.originalDose?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun MedicationEditor(
    item: MedicationItem?,
    onSave: (MedicationItem) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(item?.id) { mutableStateOf(item?.name.orEmpty()) }
    var dose by rememberSaveable(item?.id) { mutableStateOf(item?.dosage.orEmpty()) }
    var time by rememberSaveable(item?.id) { mutableStateOf(item?.time.orEmpty()) }
    val context = LocalContext.current
    var reminder by rememberSaveable(item?.id) {
        mutableStateOf(item?.reminderMinute?.takeIf { it in 0..1439 })
    }
    var notificationsAllowed by remember { mutableStateOf(FitMedicationReminder.canNotify(context)) }
    var confirmRemove by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        notificationsAllowed = FitMedicationReminder.canNotify(context)
        onPauseOrDispose {}
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsAllowed = FitMedicationReminder.canNotify(context)
    }
    fun askNotifications() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            runCatching { context.startActivity(intent) }
        }
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(if (item == null) I18nR.string.fit_add_medication else I18nR.string.edit)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { OutlinedTextField(name, { name = it.take(120) }, label = { Text(stringResource(I18nR.string.au10_radio_name)) }, singleLine = true) }
                item { OutlinedTextField(dose, { dose = it.take(120) }, label = { Text(stringResource(I18nR.string.fit_dose)) }, singleLine = true) }
                item { OutlinedTextField(time, { time = it.take(80) }, label = { Text(stringResource(I18nR.string.clock_local)) }, singleLine = true) }
                item {
                    TextButton(onClick = {
                        val initial = fitReminderMinuteOfDay(reminder ?: 8 * 60)
                        android.app.TimePickerDialog(context, { _, hour, minute ->
                            reminder = hour * 60 + minute
                            notificationsAllowed = FitMedicationReminder.canNotify(context)
                        }, initial / 60, initial % 60, android.text.format.DateFormat.is24HourFormat(context)).show()
                    }) {
                        Text(stringResource(I18nR.string.fit_med_reminder) + (reminder?.let { " · " + reminderTime(it) } ?: ""))
                    }
                    if (reminder != null) {
                        Text(stringResource(I18nR.string.fit_med_daily), style = MaterialTheme.typography.bodySmall)
                        if (!notificationsAllowed) TextButton(onClick = { askNotifications() }) {
                            Text(stringResource(I18nR.string.permission_grant))
                        }
                        TextButton(onClick = { reminder = null }) { Text(stringResource(I18nR.string.au3_commsfreeze_off)) }
                    }
                }
                if (onRemove != null) item { TextButton(onClick = { confirmRemove = true }) { Text(stringResource(I18nR.string.hc_delete), color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(item?.copy(name = name.trim(), dosage = dose.trim(), time = time.trim(), reminderMinute = reminder)
                    ?: MedicationItem(name = name.trim(), dosage = dose.trim(), time = time.trim(), reminderMinute = reminder))
            }) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
    if (confirmRemove && onRemove != null) TelosDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = { confirmRemove = false },
        title = { Text(stringResource(I18nR.string.hc_delete)) },
        text = { Text(name) },
        confirmButton = { TextButton(onClick = { confirmRemove = false; onRemove() }) { Text(stringResource(I18nR.string.hc_delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}

/** A stored reminder minute is always read as a minute of the day, never wrapped by Calendar. */
internal fun fitReminderMinuteOfDay(minute: Int): Int = minute.coerceIn(0, 24 * 60 - 1)

@Composable
private fun reminderTime(minute: Int): String {
    val context = LocalContext.current
    val safeMinute = fitReminderMinuteOfDay(minute)
    val time = remember(safeMinute) {
        java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, safeMinute / 60); set(java.util.Calendar.MINUTE, safeMinute % 60) }.time
    }
    return android.text.format.DateFormat.getTimeFormat(context).format(time)
}
