package de.mm20.launcher2.ui.system

import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.appmanagement.privacy.PrivacyEventType
import de.mm20.launcher2.appmanagement.privacy.PrivacyTimelineEvent
import de.mm20.launcher2.appmanagement.privacy.PrivacyTimelineRepository
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.TelosInstalledAppIcon
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.layout.UiSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.monitor.MonitorStatus
import dev.izumi.appopsnext.appops.parser.WatchRegistration
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Same app + type + screen state within one day, collapsed into a single card. */
private data class WatchdogEventGroup(
    val representative: PrivacyTimelineEvent,
    val count: Int,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SystemWatchdogTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val repository: PrivacyTimelineRepository = koinInject()
    val freezeManager: FreezeManager = koinInject()

    val events by repository.events.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Read the already-running, opt-in AppOps monitor only. Never initialize or enable it here.
    val monitorStatus by produceState<MonitorStatus?>(null, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (Build.VERSION.SDK_INT >= 35) {
                while (true) {
                    value = AppOpsNextApplication.currentMonitorStatus()
                    delay(1_000)
                }
            }
        }
    }
    var selectedFilter by rememberSaveable { mutableStateOf("all") }
    var actionEvent by remember { mutableStateOf<PrivacyTimelineEvent?>(null) }
    var freezeEvent by remember { mutableStateOf<PrivacyTimelineEvent?>(null) }

    val filteredEvents = remember(events, selectedFilter) {
        val filtered = when (selectedFilter) {
            "camera" -> events.filter { it.eventType == PrivacyEventType.Camera }
            "mic" -> events.filter { it.eventType == PrivacyEventType.Microphone }
            "location" -> events.filter { it.eventType == PrivacyEventType.Location }
            "screen_off" -> events.filter { it.isScreenOff }
            else -> events
        }
        filtered.sortedByDescending { it.timestampMs }
    }

    // Group by calendar day, collapsing repeats of the same access into one counted card.
    val groupedByDay = remember(filteredEvents) {
        filteredEvents
            .groupBy { dayKey(it.timestampMs) }
            .map { (day, dayEvents) ->
                day to dayEvents
                    .groupBy { Triple(it.packageName, it.eventType, it.isScreenOff) }
                    .values
                    .map { same -> WatchdogEventGroup(same.first(), same.size) }
                    .sortedByDescending { it.representative.timestampMs }
            }
    }

    val cameraCount = events.count { it.eventType == PrivacyEventType.Camera }
    val micCount = events.count { it.eventType == PrivacyEventType.Microphone }
    val locationCount = events.count { it.eventType == PrivacyEventType.Location }
    val screenOffCount = events.count { it.isScreenOff }

    fun showSnack(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Keep the event list reachable when the header grows at large font sizes.
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = UiSpacing.Content),
            verticalArrangement = Arrangement.spacedBy(UiSpacing.Small),
        ) {
            item(key = "summary") {
                val cardColor = MaterialTheme.colorScheme.surfaceContainerHigh
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(UiSpacing.Content)
                        .telosTechCard(borderColor = telosAccentFor(1)),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                ) {
                    Column(modifier = Modifier.padding(UiSpacing.Content)) {
                        Text(
                            text = stringResource(I18nR.string.privacy_watchdog_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = readableTechTextColor(cardColor, telosAccentFor(1)),
                        )
                        Text(
                            text = stringResource(I18nR.string.privacy_watchdog_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(UiSpacing.Medium))
                        TelosDotMatrixText(
                            text = stringResource(
                                I18nR.string.sysui_c_watchdog_summary,
                                cameraCount, micCount, locationCount, screenOffCount,
                            ),
                        )
                    }
                }
            }
            item(key = "monitoring-status") {
                // The AppOps status is real, but its event stream is not connected to this
                // session-only timeline. Do not equate an active watch with timeline coverage.
                val monitor = monitorStatus
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = UiSpacing.Content),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(UiSpacing.Content),
                        verticalArrangement = Arrangement.spacedBy(UiSpacing.XSmall),
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    Build.VERSION.SDK_INT < 35 -> I18nR.string.sysui_c_watchdog_monitor_unsupported
                                    monitor == null -> I18nR.string.sysui_c_watchdog_monitor_inactive
                                    monitor.partial || monitor.callbackFailure != null || monitor.registry == WatchRegistration.MISSING -> I18nR.string.sysui_c_watchdog_monitor_partial
                                    monitor.registry == WatchRegistration.UNKNOWN -> I18nR.string.sysui_c_watchdog_monitor_unconfirmed
                                    else -> I18nR.string.sysui_c_watchdog_monitor_running
                                },
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = stringResource(I18nR.string.sysui_c_watchdog_monitoring_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        if (monitor != null) Text(
                            text = stringResource(I18nR.string.sysui_c_watchdog_monitor_coverage, monitor.watchedPackages, monitor.watchedOperations),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
            item(key = "filters") {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(I18nR.string.sysui_c_watchdog_filter_label),
                        modifier = Modifier.padding(horizontal = UiSpacing.Content),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small),
                        horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small),
                    ) {
                        WatchdogFilterChip(
                            label = stringResource(I18nR.string.filter_all),
                            count = events.size,
                            icon = BaseR.drawable.apps_24px,
                            selected = selectedFilter == "all",
                        ) { selectedFilter = "all" }
                        WatchdogFilterChip(
                            label = stringResource(I18nR.string.camera_title),
                            count = cameraCount,
                            icon = BaseR.drawable.ic_glyph_camera,
                            selected = selectedFilter == "camera",
                        ) { selectedFilter = "camera" }
                        WatchdogFilterChip(
                            label = stringResource(I18nR.string.desktop_perm_microphone),
                            count = micCount,
                            icon = BaseR.drawable.mic_24px,
                            selected = selectedFilter == "mic",
                        ) { selectedFilter = "mic" }
                        WatchdogFilterChip(
                            label = stringResource(I18nR.string.preference_location),
                            count = locationCount,
                            icon = BaseR.drawable.directions_24px,
                            selected = selectedFilter == "location",
                        ) { selectedFilter = "location" }
                        WatchdogFilterChip(
                            label = stringResource(I18nR.string.privacy_watchdog_filter_screen_off),
                            count = screenOffCount,
                            icon = BaseR.drawable.visibility_off_24px,
                            selected = selectedFilter == "screen_off",
                        ) { selectedFilter = "screen_off" }
                    }
                }
            }
            if (filteredEvents.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(UiSpacing.Large),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
                    ) {
                        Text(
                            text = stringResource(
                                if (selectedFilter == "all") I18nR.string.privacy_watchdog_no_events
                                else I18nR.string.sysui_c_watchdog_no_events_filter,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (selectedFilter != "all") {
                            TextButton(onClick = { selectedFilter = "all" }) {
                                Text(stringResource(I18nR.string.sysui_c_watchdog_clear_filter))
                            }
                        }
                    }
                }
            } else {
                groupedByDay.forEach { (day, groups) ->
                    stickyHeader(key = "day:$day") {
                        Text(
                            text = dayLabel(groups.first().representative.timestampMs),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(groups, key = { "event:${it.representative.id}" }) { group ->
                        WatchdogEventCard(group) { actionEvent = group.representative }
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(UiSpacing.Content),
        )
    }

    actionEvent?.let { ev ->
        val label = rememberAppLabel(ev.packageName)
        TelosBottomSheet(
            onDismissRequest = { actionEvent = null },
            containerColor = virtualAppPopup(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(UiSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TelosInstalledAppIcon(packageName = ev.packageName)
                    Column(Modifier.padding(start = UiSpacing.Medium)) {
                        Text(text = label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = ev.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = watchdogTypeLabel(ev.eventType) +
                                if (ev.isScreenOff) {
                                    " · " + stringResource(I18nR.string.sysui_c_watchdog_screen_off)
                                } else {
                                    ""
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = watchdogTimeText(ev.timestampMs) + (ev.durationMs?.let { " · " + stringResource(I18nR.string.sysui_c_watchdog_duration_ms, it) } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    onClick = {
                        actionEvent = null
                        freezeEvent = ev
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(I18nR.string.freeze_widget_freeze_now))
                }
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ev.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                        actionEvent = null
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(I18nR.string.menu_app_info))
                }
            }
        }
    }

    freezeEvent?.let { ev ->
        val label = rememberAppLabel(ev.packageName)
        AlertDialog(
            onDismissRequest = { freezeEvent = null },
            title = { Text(stringResource(I18nR.string.sysui_c_watchdog_confirm_freeze_title, label)) },
            text = { Text(stringResource(I18nR.string.sysui_c_watchdog_confirm_freeze_message)) },
            confirmButton = {
                TextButton(onClick = {
                    freezeEvent = null
                    scope.launch {
                        val frozen = runCatching { freezeManager.freeze(ev.packageName) }
                            .getOrDefault(emptySet())
                        showSnack(
                            if (ev.packageName in frozen) {
                                context.getString(I18nR.string.sysui_c_watchdog_frozen, label)
                            } else {
                                context.getString(I18nR.string.sysui_c_watchdog_freeze_failed, label)
                            },
                        )
                    }
                }) { Text(stringResource(I18nR.string.sysui_c_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { freezeEvent = null }) {
                    Text(stringResource(I18nR.string.sysui_c_cancel))
                }
            },
        )
    }
}

@Composable
private fun WatchdogFilterChip(
    label: String,
    count: Int,
    icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(I18nR.string.sysui_c_watchdog_filter_count, label, count)) },
        leadingIcon = {
            Icon(painter = painterResource(icon), contentDescription = null)
        },
    )
}

@Composable
private fun WatchdogEventCard(group: WatchdogEventGroup, onClick: () -> Unit) {
    val ev = group.representative
    val label = rememberAppLabel(ev.packageName)
    val typeLabel = watchdogTypeLabel(ev.eventType)
    val timeText = watchdogTimeText(ev.timestampMs)
    val baseDescription = stringResource(
        I18nR.string.sysui_c_watchdog_event_description,
        label, typeLabel, timeText,
    )
    val description = if (group.count > 1) {
        baseDescription + ", " +
            stringResource(I18nR.string.sysui_c_watchdog_event_count, group.count)
    } else {
        baseDescription
    }
    val cardColor = MaterialTheme.colorScheme.surfaceContainer
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UiSpacing.Content)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        Row(
            modifier = Modifier.padding(UiSpacing.Content),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TelosInstalledAppIcon(packageName = ev.packageName)
            Column(
                modifier = Modifier.weight(1f).padding(start = UiSpacing.Medium),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.XSmall),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = ev.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(typeLabel)
                        if (ev.isScreenOff) {
                            append(" · ")
                            append(stringResource(I18nR.string.sysui_c_watchdog_screen_off))
                        }
                        if (group.count > 1) {
                            append(" · ")
                            append(stringResource(I18nR.string.sysui_c_watchdog_event_count, group.count))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ev.isScreenOff) {
                        readableTechTextColor(cardColor, telosAccentFor(2))
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (ev.details.isNotBlank()) {
                    Text(
                        text = ev.details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = timeText + (ev.durationMs?.let { " · " + stringResource(I18nR.string.sysui_c_watchdog_duration_ms, it) } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun rememberAppLabel(packageName: String): String {
    val context = LocalContext.current
    val label by produceState(initialValue = packageName, packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(packageName)
        }
    }
    return label
}

@Composable
private fun watchdogTypeLabel(type: PrivacyEventType): String = stringResource(
    when (type) {
        PrivacyEventType.Camera -> I18nR.string.sysui_c_watchdog_type_camera
        PrivacyEventType.Microphone -> I18nR.string.sysui_c_watchdog_type_microphone
        PrivacyEventType.Location -> I18nR.string.sysui_c_watchdog_type_location
        PrivacyEventType.Clipboard -> I18nR.string.sysui_c_watchdog_type_clipboard
        PrivacyEventType.BlockedNetwork -> I18nR.string.sysui_c_watchdog_type_blocked_network
        PrivacyEventType.ScreenOffAccess -> I18nR.string.sysui_c_watchdog_type_screen_off_access
    },
)

/** Relative time plus the absolute clock time, e.g. "5 min ago · 14:32". */
@Composable
private fun watchdogTimeText(timestampMs: Long): String {
    val relative = remember(timestampMs) {
        DateUtils.getRelativeTimeSpanString(
            timestampMs,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        ).toString()
    }
    val absolute = remember(timestampMs) {
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestampMs))
    }
    return "$relative · $absolute"
}

@Composable
private fun dayLabel(timestampMs: Long): String = when {
    DateUtils.isToday(timestampMs) -> stringResource(I18nR.string.sysui_c_watchdog_today)
    DateUtils.isToday(timestampMs + DateUtils.DAY_IN_MILLIS) ->
        stringResource(I18nR.string.sysui_c_watchdog_yesterday)
    else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestampMs))
}

private fun dayKey(timestampMs: Long): String {
    val calendar = Calendar.getInstance().apply { timeInMillis = timestampMs }
    return "%04d-%02d-%02d".format(
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1,
        calendar.get(Calendar.DAY_OF_MONTH),
    )
}
