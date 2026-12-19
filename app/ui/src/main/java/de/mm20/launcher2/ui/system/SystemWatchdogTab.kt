package de.mm20.launcher2.ui.system

import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.appmanagement.privacy.PrivacyEventType
import de.mm20.launcher2.appmanagement.privacy.PrivacyTimelineEvent
import de.mm20.launcher2.appmanagement.privacy.PrivacyTimelineRepository
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCommandHud
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.TelosHudAction
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemWatchdogTab() {
    val context = LocalContext.current
    val repository: PrivacyTimelineRepository = koinInject()
    val freezeManager: FreezeManager = koinInject()

    val events by repository.events.collectAsStateWithLifecycle()
    var selectedFilter by rememberSaveable { mutableStateOf("all") }
    var actionEvent by remember { mutableStateOf<PrivacyTimelineEvent?>(null) }

    val filteredEvents = remember(events, selectedFilter) {
        when (selectedFilter) {
            "camera" -> events.filter { it.eventType == PrivacyEventType.Camera }
            "mic" -> events.filter { it.eventType == PrivacyEventType.Microphone }
            "location" -> events.filter { it.eventType == PrivacyEventType.Location }
            "screen_off" -> events.filter { it.isScreenOff }
            else -> events
        }
    }

    val cameraCount = events.count { it.eventType == PrivacyEventType.Camera }
    val micCount = events.count { it.eventType == PrivacyEventType.Microphone }
    val locationCount = events.count { it.eventType == PrivacyEventType.Location }
    val screenOffCount = events.count { it.isScreenOff }

    // Keep the event list reachable when the header grows at large font sizes.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "summary") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .telosTechCard(borderColor = TelosCyber.NeonGreen),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(I18nR.string.privacy_watchdog_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TelosCyber.NeonGreen
                    )
                    Text(
                        text = stringResource(I18nR.string.privacy_watchdog_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    TelosDotMatrixText(
                        text = "CAM: $cameraCount | MIC: $micCount | LOC: $locationCount | OFF: $screenOffCount"
                    )
                }
            }
        }
        item(key = "filters") {
            TelosCommandHud(
                pinnedActionsKey = "system_watchdog",
                actions = listOf(
                    TelosHudAction(
                        id = "all",
                        icon = de.mm20.launcher2.base.R.drawable.apps_24px,
                        label = stringResource(I18nR.string.filter_all),
                        selected = selectedFilter == "all",
                        onClick = { selectedFilter = "all" },
                    ),
                    TelosHudAction(
                        id = "camera",
                        icon = de.mm20.launcher2.base.R.drawable.ic_glyph_camera,
                        label = stringResource(I18nR.string.camera_title),
                        selected = selectedFilter == "camera",
                        badge = cameraCount.takeIf { it > 0 }?.toString(),
                        onClick = { selectedFilter = "camera" },
                    ),
                    TelosHudAction(
                        id = "mic",
                        icon = de.mm20.launcher2.base.R.drawable.mic_24px,
                        label = stringResource(I18nR.string.desktop_perm_microphone),
                        selected = selectedFilter == "mic",
                        badge = micCount.takeIf { it > 0 }?.toString(),
                        onClick = { selectedFilter = "mic" },
                    ),
                    TelosHudAction(
                        id = "location",
                        icon = de.mm20.launcher2.base.R.drawable.directions_24px,
                        label = stringResource(I18nR.string.preference_location),
                        selected = selectedFilter == "location",
                        badge = locationCount.takeIf { it > 0 }?.toString(),
                        onClick = { selectedFilter = "location" },
                    ),
                    TelosHudAction(
                        id = "screen_off",
                        icon = de.mm20.launcher2.base.R.drawable.visibility_off_24px,
                        label = stringResource(I18nR.string.privacy_watchdog_filter_screen_off),
                        selected = selectedFilter == "screen_off",
                        badge = screenOffCount.takeIf { it > 0 }?.toString(),
                        onClick = { selectedFilter = "screen_off" },
                    )
                )
            )
        }
        if (filteredEvents.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(I18nR.string.privacy_watchdog_no_events),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(filteredEvents, key = { "event:${it.id}" }) { ev ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { actionEvent = ev },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ev.packageName,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${ev.eventType} ${if (ev.isScreenOff) "[SCREEN-OFF]" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ev.isScreenOff) TelosCyber.NeonMagenta else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    actionEvent?.let { ev ->
        TelosBottomSheet(
            onDismissRequest = { actionEvent = null },
            containerColor = virtualAppPopup()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = ev.packageName,
                    style = MaterialTheme.typography.titleMedium
                )
                Button(
                    onClick = {
                        CoroutineScope(Dispatchers.IO).launch {
                            freezeManager.freeze(ev.packageName)
                        }
                        Toast.makeText(context, "Freezing ${ev.packageName}", Toast.LENGTH_SHORT).show()
                        actionEvent = null
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(stringResource(I18nR.string.freeze_widget_freeze_now))
                }
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ev.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        actionEvent = null
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(stringResource(I18nR.string.menu_app_info))
                }
            }
        }
    }
}
