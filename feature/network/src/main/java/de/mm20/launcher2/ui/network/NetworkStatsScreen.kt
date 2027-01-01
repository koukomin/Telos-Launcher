package de.mm20.launcher2.ui.network
import de.mm20.launcher2.i18n.R as I18nR

import android.text.format.Formatter
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.network.api.*
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.network.firewall.NetAppIcon
import de.mm20.launcher2.ui.network.firewall.NetworkPackageFirewallRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.ui.layout.UiSpacing

@Serializable data object NetworkStatsRoute : NavKey

@Composable
fun NetworkStatsScreen() {
    val logs: LogController = koinInject()
    val directory: AppDirectory = koinInject()
    val apps by directory.apps.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    var hours by de.mm20.launcher2.ui.component.rememberPersistentUiState("network.stats.hours", 24)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle) {
        pollWhileStarted(lifecycle, 60_000L) { now = System.currentTimeMillis() }
    }
    val end = now
    val start = now - hours.toLong() * 60 * 60 * 1000
    // Null until the first aggregate arrives, so loading is not shown as "no traffic".
    val totalsOrNull by remember(logs, start, end) {
        logs.connections(LogFilter(sinceMs = start, limit = 100_000)).map { NetworkTrafficStats.aggregate(it, start, end) }.flowOn(Dispatchers.Default)
    }.collectAsStateWithLifecycle<NetworkTrafficTotals?>(null)
    val totals = totalsOrNull ?: NetworkTrafficTotals()
    var query by rememberSaveable { mutableStateOf("") }
    val appIndex = remember(apps) { apps.associateBy { it.appId } }
    val format = remember(context) { { bytes: Long -> Formatter.formatShortFileSize(context, bytes) } }
    val filteredApps = remember(totals.apps, query, appIndex) {
        val needle = query.trim()
        if (needle.isEmpty()) totals.apps else totals.apps.filter { traffic ->
            val app = appIndex[traffic.appId]
            (app?.label ?: directory.labelFor(traffic.appId)).contains(needle, ignoreCase = true) ||
                app?.packageName?.contains(needle, ignoreCase = true) == true
        }
    }
    PreferenceScreen(title = stringResource(I18nR.string.netstats_title), bottomBar = { NetworkNavigationBar(NetworkSection.Stats) }) {
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small)) {
                listOf(1 to I18nR.string.netfw_temp_1h, 24 to I18nR.string.netstats_day, 168 to I18nR.string.intruder_photo_retention_7d).forEach { (value, label) ->
                    FilterChip(selected = hours == value, onClick = { hours = value; now = System.currentTimeMillis() }, label = { Text(stringResource(label)) })
                }
            }
        }
        item {
            val clearSearchIcon: (@Composable () -> Unit)? = if (query.isEmpty()) null else {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            painter = androidx.compose.ui.res.painterResource(BaseR.drawable.close_24px),
                            contentDescription = stringResource(I18nR.string.netui_a_stats_search_clear),
                        )
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(I18nR.string.netui_a_stats_search)) },
                singleLine = true,
                trailingIcon = clearSearchIcon,
            )
        }
        if (totalsOrNull == null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.Small)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        stringResource(I18nR.string.netui_a_stats_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                FlowRow(Modifier.fillMaxWidth().padding(UiSpacing.Content), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(UiSpacing.Content)) {
                    @Composable fun Total(label: Int, bytes: Long) {
                        Column(Modifier.widthIn(min = 100.dp).semantics(mergeDescendants = true) {}) {
                            Text(format(bytes), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Total(I18nR.string.netstats_unmetered, totals.unmetered)
                    Total(I18nR.string.netstats_metered, totals.metered)
                    Total(I18nR.string.netstats_total, totals.bytes)
                    if (totals.unknownMetering > 0) Total(I18nR.string.netstats_unknown, totals.unknownMetering)
                }
            }
        }
        item {
            Text(stringResource(I18nR.string.netstats_note), Modifier.padding(horizontal = UiSpacing.Small), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(I18nR.string.netfw_l_stats, totals.connections - totals.blocked, totals.blocked), Modifier.padding(UiSpacing.Small))
        }
        if (totalsOrNull != null && totals.apps.isEmpty()) {
            item {
                Text(
                    stringResource(I18nR.string.netui_a_stats_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(UiSpacing.Small),
                )
            }
        } else if (totalsOrNull != null && filteredApps.isEmpty()) {
            item {
                Text(
                    stringResource(I18nR.string.netui_a_stats_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(UiSpacing.Small),
                )
            }
        }
        items(filteredApps.size, key = { filteredApps[it].appId }) { index ->
            val traffic = filteredApps[index]
            val app = appIndex[traffic.appId]
            val appLabel = app?.label ?: directory.labelFor(traffic.appId)
            val sharePercent = if (totals.bytes <= 0) 0 else ((traffic.bytes * 100) / totals.bytes).toInt()
            val shareDescription = stringResource(I18nR.string.netui_a_stats_share_desc, appLabel, sharePercent)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Preference(title = appLabel,
                    summary = stringResource(I18nR.string.nwg_traffic, format(traffic.received), format(traffic.sent)),
                    icon = { NetAppIcon(app?.packageName) },
                    onClick = { app?.packageName?.let { backStack.add(NetworkPackageFirewallRoute(it)) } })
                LinearProgressIndicator(progress = { if (totals.bytes <= 0) 0f else (traffic.bytes.toDouble() / totals.bytes).toFloat().coerceIn(0f,1f) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = UiSpacing.Content).padding(bottom = UiSpacing.Medium)
                    .semantics { contentDescription = shareDescription })
            }
        }
    }
}
