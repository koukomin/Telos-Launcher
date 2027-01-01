package de.mm20.launcher2.ui.fit

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

internal object FitBedtime {
    private const val Notify = "telos.fit.BEDTIME"
    private const val Channel = "fit_bedtime"
    private const val AlarmId = 1867
    private const val AlertId = 1868

    fun minute(context: Context) = FitDiary.prefs(context).getInt("bedtime_minute", 22 * 60).coerceIn(0, 1439)
    fun enabled(context: Context) = FitDiary.prefs(context).getBoolean("bedtime_enabled", false)
    fun canNotify(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun update(context: Context, minute: Int, enabled: Boolean) {
        FitDiary.prefs(context).edit().putInt("bedtime_minute", minute.coerceIn(0, 1439))
            .putBoolean("bedtime_enabled", enabled).apply()
        schedule(context)
    }

    private fun alarm(context: Context) = PendingIntent.getBroadcast(context, AlarmId,
        Intent(context, FitBedtimeReceiver::class.java).setAction(Notify),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        if (!enabled(context)) {
            manager.cancel(alarm(context))
            FitDiary.prefs(context).edit().remove("bedtime_next").apply()
            return
        }
        val due = FitMedicationReminder.next(Instant.now(), ZoneId.systemDefault(), minute(context)).toEpochMilli()
        FitDiary.prefs(context).edit().putLong("bedtime_next", due).apply()
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, alarm(context))
    }

    fun receive(context: Context, action: String?) {
        val now = System.currentTimeMillis()
        val due = FitDiary.prefs(context).getLong("bedtime_next", Long.MAX_VALUE)
        if (action == Notify && (due in (now - 45 * 60_000)..now) && enabled(context) && canNotify(context)) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(NotificationChannel(Channel, context.getString(I18nR.string.fit_bedtime), NotificationManager.IMPORTANCE_DEFAULT))
            val launch = PendingIntent.getActivity(context, AlertId,
                SettingsDeepLinkContract.virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FIT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            manager.notify(AlertId, NotificationCompat.Builder(context, Channel)
                .setSmallIcon(BaseR.drawable.ic_glyph_fit)
                .setContentTitle(context.getString(I18nR.string.fit_bedtime))
                .setContentIntent(launch).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).build())
        }
        schedule(context)
    }
}

class FitBedtimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { FitBedtime.receive(context.applicationContext, intent.action) }
    }
}

@Composable
internal fun FitWellnessDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: java.util.Locale.getDefault()
    var minute by rememberSaveable { mutableIntStateOf(FitBedtime.minute(context)) }
    var reminder by rememberSaveable { mutableStateOf(FitBedtime.enabled(context)) }
    var permissionDenied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        reminder = granted && FitBedtime.canNotify(context)
        permissionDenied = !reminder
        FitBedtime.update(context, minute, reminder)
    }
    var seconds by rememberSaveable { mutableIntStateOf(60) }
    var start by rememberSaveable { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var finished by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(start, seconds) {
        // elapsedRealtime resets on reboot; a restored start in the future
        // would otherwise stall the timer until the clock catches up.
        if (start > SystemClock.elapsedRealtime()) { start = 0L; elapsed = 0L }
        while (start > 0) {
            elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(0)
            if (elapsed >= seconds * 1000) { start = 0L; finished = true; break }
            delay(100)
        }
    }
    val active = start > 0
    val phase = elapsed % 10_000
    val inhale = phase < 4000
    val progress = if (!active) 0.2f else if (inhale) phase / 4000f else (10_000 - phase) / 6000f
    val accent = MaterialTheme.colorScheme.primary
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = virtualAppPopup(), title = { Text(stringResource(I18nR.string.au_music_sleep)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text(stringResource(I18nR.string.fit_bedtime), style = MaterialTheme.typography.titleLarge)
                    val whenText = LocalTime.of(minute / 60, minute % 60)
                        .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
                    OutlinedButton(onClick = {
                        TimePickerDialog(context, { _, hour, min ->
                            minute = hour * 60 + min
                            FitBedtime.update(context, minute, reminder)
                        }, minute / 60, minute % 60, DateFormat.is24HourFormat(context)).show()
                    }) { Text(whenText) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(I18nR.string.web_app_shortcut_enable_notifications), Modifier.weight(1f))
                        val reminderLabel = stringResource(I18nR.string.web_app_shortcut_enable_notifications)
                        Switch(reminder, modifier = Modifier.semantics {
                            contentDescription = reminderLabel
                        }, onCheckedChange = {
                            if (it && !FitBedtime.canNotify(context) && Build.VERSION.SDK_INT >= 33) {
                                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                reminder = it && FitBedtime.canNotify(context)
                                permissionDenied = it && !reminder
                                FitBedtime.update(context, minute, reminder)
                            }
                        })
                    }
                    if (permissionDenied) {
                        Text(stringResource(I18nR.string.permission_grant), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                )
                            }
                        }) { Text(stringResource(I18nR.string.fit_open_notification_settings)) }
                    }
                }
                item {
                    HorizontalDivider()
                    Text(stringResource(I18nR.string.fit_breathing), style = MaterialTheme.typography.titleLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(60, 120, 180).forEach { value ->
                            FilterChip(seconds == value, { seconds = value; finished = false }, { Text("${value / 60} min") }, enabled = !active)
                        }
                    }
                    val phaseText = stringResource(when {
                        finished -> I18nR.string.action_done
                        !active -> I18nR.string.fit_breathing
                        inhale -> I18nR.string.fit_inhale
                        else -> I18nR.string.fit_exhale
                    }) + " · " + FitGpsMath.displayTime((seconds - elapsed.takeIf { active || finished }.orZero() / 1000).coerceAtLeast(0))
                    Canvas(
                        Modifier.fillMaxWidth().height(112.dp)
                            .clearAndSetSemantics { contentDescription = phaseText }
                    ) {
                        drawCircle(accent.copy(alpha = .15f), size.minDimension * .46f)
                        drawCircle(accent, size.minDimension * (.18f + .24f * progress))
                    }
                    Text(phaseText, style = MaterialTheme.typography.titleMedium)
                    Button(onClick = {
                        if (active) { start = 0L; elapsed = 0 }
                        else { elapsed = 0; finished = false; start = SystemClock.elapsedRealtime() }
                    }) { Text(stringResource(if (active) I18nR.string.hc_stop else I18nR.string.clock_start)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

private fun Long?.orZero() = this ?: 0L
