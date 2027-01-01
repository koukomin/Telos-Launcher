package de.mm20.launcher2.ui.fit

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/**
 * Self-contained reminders / quick-actions / share section.
 * Integration: place inside the Fit dashboard/settings (one call site) —
 * deliberately not wired here to avoid overlapping dashboard edits.
 * Every control is labelled for TalkBack; rows keep 48dp targets and wrap
 * at large font scales instead of shrinking text.
 */
@Composable
internal fun FitRemindersSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var configs by remember { mutableStateOf(FitDailyReminders.load(context)) }
    var permission by remember { mutableStateOf(FitDailyReminders.permissionState(context)) }
    var snapshot by remember { mutableStateOf<FitDaySnapshot?>(null) }

    LaunchedEffect(Unit) {
        snapshot = runCatching { FitHomeWidgetProvider.loadSnapshot(context) }.getOrNull()
        permission = FitDailyReminders.permissionState(context)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        permission = FitDailyReminders.permissionState(context)
        if (FitNotifyPermissionResolver.canDeliver(permission)) {
            FitDailyReminders.schedule(context)
        }
    }

    fun update(updated: List<FitReminderConfig>) {
        configs = updated
        FitDailyReminders.save(context, updated)
    }

    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(I18nR.string.fit_reminders_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(I18nR.string.fit_reminders_explainer),
            style = MaterialTheme.typography.bodyMedium,
        )

        when (permission) {
            FitNotifyPermission.DENIED -> {
                Text(
                    stringResource(I18nR.string.fit_reminder_permission_denied),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(I18nR.string.fit_reminder_permission_allow)) }
            }
            FitNotifyPermission.NOTIFICATIONS_OFF,
            FitNotifyPermission.CHANNEL_OFF,
            -> {
                Text(
                    stringResource(I18nR.string.fit_reminder_notifications_off),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(I18nR.string.fit_open_notification_settings)) }
            }
            FitNotifyPermission.GRANTED, FitNotifyPermission.NOT_REQUIRED -> Unit
        }

        configs.forEach { config ->
            val labelRes = when (config.kind) {
                FitReminderKind.WATER -> I18nR.string.fit_reminder_water_title
                FitReminderKind.MEAL -> I18nR.string.fit_reminder_meal_title
                FitReminderKind.WEIGH_IN -> I18nR.string.fit_reminder_weigh_title
            }
            val label = stringResource(labelRes)
            val times = config.minutes.joinToString(", ") { minute ->
                LocalTime.ofSecondOfDay(minute * 60L)
                    .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            }
            ListItem(
                headlineContent = { Text(label) },
                supportingContent = { Text(times) },
                trailingContent = {
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = { enabled ->
                            if (enabled &&
                                permission == FitNotifyPermission.DENIED &&
                                Build.VERSION.SDK_INT >= 33
                            ) {
                                permissionLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS,
                                )
                            }
                            update(
                                configs.map {
                                    if (it.kind == config.kind) it.copy(enabled = enabled) else it
                                },
                            )
                        },
                        modifier = Modifier.semantics { contentDescription = label },
                    )
                },
            )
            if (config.enabled) {
                TextButton(
                    onClick = {
                        val first = config.minutes.firstOrNull() ?: 9 * 60
                        TimePickerDialog(
                            context,
                            { _, hour, minute ->
                                val picked = hour * 60 + minute
                                val minutes = if (config.kind == FitReminderKind.WATER) {
                                    // Keep the other water slots, move the first.
                                    (listOf(picked) + config.minutes.drop(1))
                                } else {
                                    listOf(picked)
                                }
                                update(
                                    configs.map {
                                        if (it.kind == config.kind) {
                                            it.copy(minutes = minutes).sanitized()
                                        } else {
                                            it
                                        }
                                    },
                                )
                            },
                            first / 60, first % 60,
                            DateFormat.is24HourFormat(context),
                        ).show()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(I18nR.string.fit_reminder_change_time, label),
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        runCatching {
                            FitJournalRepository.get(context)
                                .changeWater(FitDiary.today(), 250)
                        }
                        FitHomeWidgetProvider.refresh(context)
                        snapshot = runCatching {
                            FitHomeWidgetProvider.loadSnapshot(context)
                        }.getOrNull()
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(I18nR.string.fit_quick_water)) }

            val current = snapshot
            OutlinedButton(
                onClick = {
                    if (current == null) return@OutlinedButton
                    val text = FitShareSummary.build(
                        current,
                        FitShareLabels(
                            title = context.getString(I18nR.string.fit_share_summary_title),
                            steps = context.getString(I18nR.string.fit_steps),
                            calories = context.getString(I18nR.string.fit_calories),
                            water = context.getString(I18nR.string.fit_water),
                            streakDays = context.getString(I18nR.string.fit_share_streak_label),
                        ),
                    )
                    // Local text only: the user picks the target app, or none.
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, text),
                                context.getString(I18nR.string.fit_share_summary_title),
                            ),
                        )
                    }
                },
                enabled = current != null,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(I18nR.string.fit_share_summary)) }
        }
        Text(
            stringResource(I18nR.string.fit_share_summary_explainer),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
