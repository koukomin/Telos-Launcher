package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitHealthHub
import de.mm20.launcher2.services.health.FitHealthState
import de.mm20.launcher2.services.health.FitConnection
import de.mm20.launcher2.services.health.FitMetric
import de.mm20.launcher2.services.health.FitHealthSourceId
import de.mm20.launcher2.services.health.FitHealthSharing
import de.mm20.launcher2.services.health.FitShareIssue
import de.mm20.launcher2.services.health.FitShareStatus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.telosTechCard

@Composable
internal fun FitSourcesPane(
    health: FitHealthState,
    sharing: Boolean,
    shareStatus: FitShareStatus,
    onRetryShare: () -> Unit,
    onShareToggle: (Boolean) -> Unit,
    onRequestShare: () -> Unit,
    cycleTrackerEnabled: Boolean = false,
    onToggleCycleTracker: (Boolean) -> Unit = {},
    onRequestHealthConnect: () -> Unit,
    onOpenHealthConnect: () -> Unit,
    onUpdateHealthConnect: () -> Unit,
    onRefresh: () -> Unit,
    onOpenVendor: (String) -> Unit,
) {
    val context = LocalContext.current
    val neonCyan = Color(0xFF00F0FF)
    val packages = health.metricSources.values.flatMap { it.packages }.toSet()
    val sourceLabels by produceState(emptyMap<String, String>(), packages) {
        value = withContext(Dispatchers.IO) {
            packages.associateWith { pkg ->
                runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }
                    .getOrDefault(pkg)
            }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = Color(0xFFFF007F)),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(I18nR.string.fit_cycle_tracker), fontWeight = FontWeight.Bold)
                        Text(stringResource(I18nR.string.fit_cycle_tracker_summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val cycleLabel = stringResource(I18nR.string.fit_cycle_tracker)
                    androidx.compose.material3.Switch(
                        checked = cycleTrackerEnabled,
                        onCheckedChange = onToggleCycleTracker,
                        modifier = Modifier.semantics { contentDescription = cycleLabel },
                    )
                }
            }
        }
        item {
            Text(
                stringResource(I18nR.string.fit_sources_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        itemsIndexed(FitHealthHub.vendors, key = { index, vendor -> "${vendor.packageName}_${vendor.id}_$index" }) { _, vendor ->
            val isHealthConnect = vendor.id == FitHealthSourceId.HealthConnect
            val installed = androidx.compose.runtime.remember(vendor.packageName) {
                !isHealthConnect && FitHealthHub.isInstalled(context, vendor.packageName)
            }
            val title = stringResource(
                when (vendor.id) {
                    FitHealthSourceId.HealthConnect -> I18nR.string.fit_source_health_connect
                    FitHealthSourceId.GoogleFit -> I18nR.string.fit_source_google_fit
                    FitHealthSourceId.Garmin -> I18nR.string.fit_source_garmin
                    FitHealthSourceId.Samsung -> I18nR.string.fit_source_samsung
                    FitHealthSourceId.Huawei -> I18nR.string.fit_source_huawei
                }
            )
            val summary = if (isHealthConnect) {
                when (health.connection) {
                    FitConnection.Checking -> null
                    FitConnection.Unavailable -> I18nR.string.fit_medical_unavailable
                    FitConnection.UpdateRequired -> I18nR.string.fit_health_install_update
                    FitConnection.PermissionRequired -> I18nR.string.fit_source_grant
                    FitConnection.Connected -> I18nR.string.fit_health_connected
                    FitConnection.Slow -> I18nR.string.fit_health_slow
                    FitConnection.Error -> I18nR.string.fit_health_read_error
                }
            } else if (installed) I18nR.string.fit_source_installed_bridge else I18nR.string.fit_source_not_installed
            Surface(
                modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = neonCyan),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, fontWeight = FontWeight.Bold)
                    summary?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                    if (isHealthConnect) {
                        if (health.connection == FitConnection.Checking) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (health.readFailed) Text(stringResource(I18nR.string.fit_health_read_error))
                        FitMetric.entries.forEach { metric ->
                            val reading = health.metricSources[metric] ?: return@forEach
                            val label = when (metric) {
                                FitMetric.Steps -> I18nR.string.fit_steps
                                FitMetric.Calories -> I18nR.string.fit_calories
                                FitMetric.Distance -> I18nR.string.fit_distance
                                FitMetric.HeartRate -> I18nR.string.fit_heart_rate
                                FitMetric.Sleep -> I18nR.string.au_music_sleep
                                FitMetric.Weight -> I18nR.string.fit_weight
                                FitMetric.Height -> I18nR.string.fit_height
                                FitMetric.Hydration -> I18nR.string.fit_water
                                FitMetric.Exercise -> I18nR.string.fit_exercise
                                FitMetric.BodyFat -> I18nR.string.fit_body_fat
                            }
                            val value = when (metric) {
                                FitMetric.Steps -> health.day.steps?.toString()
                                FitMetric.Calories -> health.day.caloriesKcal?.let { "$it kcal" }
                                FitMetric.Distance -> health.day.distanceMeters?.let { "${"%.2f".format(it / 1_000)} km" }
                                FitMetric.HeartRate -> health.day.heartRateBpm?.let { "$it bpm" }
                                FitMetric.Sleep -> health.day.sleepHours?.let { "${"%.1f".format(it)} h" }
                                FitMetric.Weight -> health.day.weightKg?.let { "${"%.1f".format(it)} kg" }
                                FitMetric.Height -> health.day.heightCm?.let { "${it.toInt()} cm" }
                                FitMetric.Hydration -> health.day.hydrationMl?.let { "$it mL" }
                                FitMetric.Exercise -> health.day.exerciseMinutes?.let { "$it min" }
                                FitMetric.BodyFat -> health.day.bodyFatPercent?.let { "${"%.1f".format(it)}%" }
                            }
                            val names = reading.packages.map { sourceLabels[it] ?: it }.sorted()
                            val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date.from(reading.readAt))
                            Text(listOfNotNull(stringResource(label), value).joinToString(" · "), style = MaterialTheme.typography.titleSmall)
                            if (names.isNotEmpty()) Text(names.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                            Text(stringResource(I18nR.string.au3_commsfreeze_last_sync, time), style = MaterialTheme.typography.bodySmall)
                            // Latest-in-30-days readings carry their measurement date.
                            val measuredAt = when (metric) {
                                FitMetric.Weight -> health.day.weightAt
                                FitMetric.Height -> health.day.heightAt
                                FitMetric.BodyFat -> health.day.bodyFatAt
                                else -> null
                            }
                            measuredAt?.let { at ->
                                val measured = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date.from(at))
                                Text(stringResource(I18nR.string.fit_measured_on, measured),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (health.missingPermissions.isNotEmpty()) {
                            FilledTonalButton(onClick = onRequestHealthConnect) {
                                Text(stringResource(I18nR.string.fit_grant_read))
                            }
                        }
                        if (health.connection == FitConnection.UpdateRequired) {
                            FilledTonalButton(onClick = onUpdateHealthConnect) {
                                Text(stringResource(I18nR.string.fit_health_install_update))
                            }
                        }
                        if (health.sdkAvailable) {
                            OutlinedButton(onClick = onOpenHealthConnect) {
                                Text(stringResource(I18nR.string.fit_source_manage))
                            }
                        }
                        Text(stringResource(I18nR.string.fit_share_health), style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(stringResource(I18nR.string.fit_share_health_summary), Modifier.weight(1f))
                            val shareLabel = stringResource(I18nR.string.fit_share_health)
                            androidx.compose.material3.Switch(
                                checked = sharing, onCheckedChange = onShareToggle,
                                modifier = Modifier.semantics { contentDescription = shareLabel },
                            )
                        }
                        if (sharing) {
                            Text(stringResource(I18nR.string.fit_sync_pending, shareStatus.pending), style = MaterialTheme.typography.bodySmall)
                            shareStatus.lastSent?.let {
                                val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
                                Text(stringResource(I18nR.string.fit_last_share, time), style = MaterialTheme.typography.bodySmall)
                            }
                            if (shareStatus.sending) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            } else if (shareStatus.pending > 0) {
                                val reason = when (shareStatus.issue) {
                                    FitShareIssue.Provider -> if (health.connection == FitConnection.UpdateRequired)
                                        I18nR.string.fit_health_install_update else I18nR.string.fit_medical_unavailable
                                    FitShareIssue.Permission -> I18nR.string.fit_source_grant
                                    FitShareIssue.Failed -> I18nR.string.fit_share_failed
                                    FitShareIssue.Slow -> I18nR.string.fit_health_slow
                                    null -> null
                                }
                                reason?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                                TextButton(onClick = onRetryShare) { Text(stringResource(I18nR.string.dl_retry)) }
                            }
                        }
                        if (sharing && health.connection == FitConnection.Unavailable) {
                            Text(stringResource(I18nR.string.fit_medical_unavailable), style = MaterialTheme.typography.bodySmall)
                        }
                        if (sharing && health.sdkAvailable && !health.writePermissions.containsAll(FitHealthSharing.permissions)) {
                            TextButton(onClick = onRequestShare) { Text(stringResource(I18nR.string.fit_grant_write)) }
                        }
                        if (health.connection != FitConnection.Checking) {
                            TextButton(onClick = onRefresh) { Text(stringResource(I18nR.string.hc_refresh)) }
                        }
                    } else if (installed) {
                        FilledTonalButton(onClick = { onOpenVendor(vendor.packageName) }) {
                            Text(stringResource(I18nR.string.fit_source_open_app))
                        }
                    }
                }
            }
        }
    }
}

