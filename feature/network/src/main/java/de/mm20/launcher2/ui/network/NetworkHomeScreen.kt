package de.mm20.launcher2.ui.network
import de.mm20.launcher2.i18n.R as I18nR

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.layout.UiSpacing
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.network.NetState
import de.mm20.launcher2.network.NetworkEngine
import de.mm20.launcher2.network.api.BlocklistController
import de.mm20.launcher2.network.api.DnsController
import de.mm20.launcher2.network.api.FirewallController
import de.mm20.launcher2.network.api.LogController
import de.mm20.launcher2.network.api.WgStatus
import de.mm20.launcher2.network.api.WireguardController
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberAppBarTitle
import de.mm20.launcher2.ui.component.TelosCyberHubTile
import de.mm20.launcher2.ui.component.TelosCyberSectionLabel
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.network.blocklists.NetworkBlocklistsRoute
import de.mm20.launcher2.ui.network.dns.NetworkDnsRoute
import de.mm20.launcher2.ui.network.firewall.NetworkFirewallRoute
import de.mm20.launcher2.ui.network.logs.NetworkLogsRoute
import de.mm20.launcher2.ui.network.tailscale.NetworkTailscaleRoute
import de.mm20.launcher2.ui.network.wireguard.NetworkWireguardRoute
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

private typealias Icons = de.mm20.launcher2.base.R.drawable

@Serializable
data object NetworkRoute : NavKey

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NetworkHomeScreen() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val engine: NetworkEngine = koinInject()
    val dnsController: DnsController = koinInject()
    val wireguard: WireguardController = koinInject()
    val logs: LogController = koinInject()
    val firewall: FirewallController = koinInject()
    val blocklists: BlocklistController = koinInject()
    val externalVpnMonitor: de.mm20.launcher2.network.vpn.ExternalVpnMonitor = koinInject()

    val state by engine.state.collectAsStateWithLifecycle()
    val externalVpn by externalVpnMonitor.state.collectAsStateWithLifecycle()
    val selectedDns by dnsController.selected.collectAsStateWithLifecycle()
    val wgConfigs by wireguard.configs.collectAsStateWithLifecycle()
    val wgStatus by wireguard.status.collectAsStateWithLifecycle()
    val stats by logs.stats.collectAsStateWithLifecycle()
    val appRules by firewall.appRules.collectAsStateWithLifecycle()
    val listsOn by blocklists.enabled.collectAsStateWithLifecycle()

    var requested by rememberSaveable { mutableStateOf(false) }
    var showStopConfirmation by rememberSaveable { mutableStateOf(false) }
    var permissionInFlight by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val continueRequest = permissionInFlight && engine.state.value is NetState.NeedsPermission
        permissionInFlight = false
        if (!continueRequest) return@rememberLauncherForActivityResult
        if (result.resultCode == Activity.RESULT_OK) engine.start()
        else {
            engine.acknowledgeError()
            Toast.makeText(context, I18nR.string.net_hub_permission_denied, Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(state, requested) {
        val current = state
        if (current is NetState.NeedsPermission && requested) {
            requested = false
            permissionInFlight = true
            try {
                permissionLauncher.launch(current.intent)
            } catch (_: android.content.ActivityNotFoundException) {
                permissionInFlight = false
                engine.acknowledgeError()
                Toast.makeText(context, I18nR.string.net_hub_permission_denied, Toast.LENGTH_LONG).show()
            }
        } else if (current is NetState.Off || current is NetState.Error || current is NetState.On) {
            requested = false
        }
    }

    val wgUp = wgConfigs.count { wgStatus[it.id] == WgStatus.Up }
    val on = state is NetState.On
    val stopAction = networkPrimaryActionStops(state, permissionInFlight)
    val statusLabel = when (state) {
        is NetState.On -> I18nR.string.net_hub_state_on
        is NetState.Starting -> I18nR.string.net_hub_state_starting
        is NetState.Error -> I18nR.string.net_hub_state_error
        is NetState.NeedsPermission -> I18nR.string.net_hub_state_permission
        else -> I18nR.string.net_hub_state_off
    }
    de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold(
        title = stringResource(I18nR.string.net_hub_title),
        subtitle = stringResource(statusLabel),
        accentColor = when (state) {
            is NetState.On -> TelosCyber.NeonCyan
            is NetState.Starting -> TelosCyber.NeonOrange
            is NetState.Error, is NetState.NeedsPermission -> TelosCyber.NeonMagenta
            else -> TelosCyber.NeonOrange
        },
        appKey = "network",
        onOpenSettings = { backStack.add(NetworkSettingsRoute) },
        bottomBar = {
            NetworkNavigationBar(NetworkSection.Home)
        },
    ) { pad ->
            LazyVerticalGrid(
                columns = GridCells.Adaptive(240.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale),
                modifier = Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).padding(horizontal = UiSpacing.Content),
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
            ) {
                if (externalVpn.isExternalActive || externalVpn.droppedAlertActive || externalVpn.torrentKillSwitchEngaged) {
                    item(key = "external-vpn", span = { GridItemSpan(maxLineSpan) }) {
                        ExternalVpnStatusCard(
                            state = externalVpn,
                            onToggleDropAlert = { externalVpnMonitor.setDropAlertEnabled(it) },
                            onDismissDropAlert = { externalVpnMonitor.dismissDropAlert() },
                            onToggleTorrentKillSwitch = { externalVpnMonitor.setTorrentKillSwitchEnabled(it) },
                            onToggleAutoResumeTelos = { externalVpnMonitor.setAutoResumeTelosVpn(it) },
                            onSelectDnsSync = { externalVpnMonitor.setDnsSyncMode(it) },
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                item(key = "power", span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = UiSpacing.Small)
                            .telosTechSurface(
                                borderColor = if (on) TelosCyber.NeonCyan else TelosCyber.NeonMagenta,
                                shape = RoundedCornerShape(20.dp)
                            )
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val accent = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                        val compactLandscape = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
                        val outerCircle = if (compactLandscape) 88.dp else 132.dp
                        val innerCircle = if (compactLandscape) 68.dp else 98.dp
                        val iconSize = if (compactLandscape) 32.dp else 42.dp
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 6.dp else 8.dp),
                        ) {
                            val powerLabel = stringResource(
                                if (stopAction) I18nR.string.net_hub_stop else I18nR.string.net_hub_start
                            )
                            Box(
                                modifier = Modifier.size(outerCircle)
                                    .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.22f), Color.Transparent)), CircleShape)
                                    .border(1.dp, accent.copy(alpha = 0.35f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                androidx.compose.material3.Surface(
                                    onClick = {
                                        if (stopAction && state is NetState.On) {
                                            // Disconnecting drops filtering/routing: confirm first.
                                            showStopConfirmation = true
                                        } else if (stopAction) {
                                            requested = false
                                            permissionInFlight = false
                                            engine.stop()
                                        } else {
                                            requested = true
                                            engine.start()
                                        }
                                    },
                                    modifier = Modifier.size(innerCircle).semantics {
                                        contentDescription = powerLabel
                                    },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    tonalElevation = 4.dp,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(painterResource(Icons.power_settings_new_24px),
                                            contentDescription = null,
                                            modifier = Modifier.size(iconSize))
                                    }
                                }
                            }
                            Text(stringResource(statusLabel), style = if (compactLandscape) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            Text(stringResource(if (stopAction) I18nR.string.net_hub_stop else I18nR.string.net_hub_start),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        if (state is NetState.Error) {
                            Text(
                                (state as NetState.Error).message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(vertical = 2.dp)
                                    .semantics { liveRegion = LiveRegionMode.Assertive }
                            )
                            TextButton(
                                onClick = { engine.acknowledgeError() },
                                modifier = Modifier.heightIn(min = UiSpacing.TouchTarget),
                            ) { Text(stringResource(I18nR.string.net_hub_dismiss)) }
                        }

                        val summary = when (state) {
                            is NetState.On -> I18nR.string.net_hub_summary_on
                            is NetState.Starting -> I18nR.string.net_hub_summary_starting
                            is NetState.NeedsPermission -> I18nR.string.net_hub_summary_permission
                            else -> I18nR.string.net_hub_summary_off
                        }
                        Text(stringResource(summary), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        if (state is NetState.Starting) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            NetworkShortcut(I18nR.string.net_hub_dns, Icons.language_24px) { backStack.add(NetworkDnsRoute) }
                            NetworkShortcut(I18nR.string.net_hub_cat_firewall, Icons.apps_24px) { backStack.add(NetworkFirewallRoute) }
                            NetworkShortcut(I18nR.string.net_hub_logs, Icons.manage_search_24px) { backStack.add(NetworkLogsRoute) }
                            NetworkShortcut(I18nR.string.nsp_title, Icons.speed_24px) { backStack.add(NetworkSpeedTestRoute) }
                        }
                    }
                }
                item(key = "traffic", span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        Modifier.fillMaxWidth().telosTechSurface().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TelosCyberSectionLabel(stringResource(I18nR.string.network_widget_device_traffic), accent = MaterialTheme.colorScheme.primary)
                        val displayRates = remember {
                            de.mm20.launcher2.network.impl.TelosNetworkSpeedometer.speedState
                                .map { it.copy(sampledAtMs = 0L) }.distinctUntilChanged()
                        }
                        val speed by displayRates.collectAsStateWithLifecycle(
                            de.mm20.launcher2.network.impl.TelosNetworkSpeedometer.SpeedState()
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${stringResource(I18nR.string.nsp_download)}  ${speed.formattedDownload}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                            Text("${stringResource(I18nR.string.nsp_upload)}  ${speed.formattedUpload}", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelLarge)
                        }
                        LiveTrafficGraph(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                        Text(
                            stringResource(
                                I18nR.string.netfw_l_app_summary,
                                stats.connectionsAllowed + stats.connectionsBlocked,
                                stats.connectionsBlocked,
                                stats.dnsAllowed + stats.dnsBlocked,
                                stats.dnsBlocked,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            stringResource(I18nR.string.net_hub_stats_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { backStack.add(NetworkStatsRoute) }) {
                            Text(stringResource(I18nR.string.netstats_title))
                        }
                    }
                }
                item(key = "route-chooser", span = { GridItemSpan(maxLineSpan) }) {
                    NetworkRouteChooser()
                }
                item(key = "tools-label", span = { GridItemSpan(maxLineSpan) }) {
                    TelosCyberSectionLabel(stringResource(I18nR.string.net_hub_cat_tools))
                }
                item(key = "tile-nextdns") {
                    TelosCyberHubTile(
                        title = "NextDNS",
                        value = stringResource(I18nR.string.nd_title),
                        icon = Icons.edit_24px,
                        accent = TelosCyber.accentFor(1),
                        onClick = { backStack.add(de.mm20.launcher2.ui.network.nextdns.NextDnsRoute) },
                    )
                }
                item(key = "tile-tor") {
                    TelosCyberHubTile(
                        title = "Tor",
                        value = stringResource(I18nR.string.nt_onion),
                        icon = Icons.visibility_off_24px,
                        accent = TelosCyber.accentFor(2),
                        onClick = { backStack.add(NetworkPrivacyRoute) },
                    )
                }
                item(key = "tile-dns") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_hub_dns),
                        value = selectedDns.name,
                        icon = Icons.language_24px,
                        accent = TelosCyber.accentFor(3),
                        onClick = { backStack.add(NetworkDnsRoute) },
                    )
                }
                item(key = "tile-firewall") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_hub_cat_firewall),
                        value = stringResource(I18nR.string.net_hub_fw_apps_n, appRules.size),
                        icon = Icons.apps_24px,
                        accent = TelosCyber.accentFor(1),
                        onClick = { backStack.add(NetworkFirewallRoute) },
                    )
                }
                item(key = "tile-system-dns") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_dns_system),
                        value = stringResource(I18nR.string.net_dns_group_system),
                        icon = Icons.language_24px,
                        accent = TelosCyber.accentFor(0),
                        onClick = { backStack.add(PrivateDnsRoute) },
                    )
                }
                item(key = "tile-tailscale") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_ts_title),
                        value = stringResource(I18nR.string.net_ts_hub),
                        icon = Icons.lock_24px,
                        accent = TelosCyber.accentFor(0),
                        onClick = { backStack.add(NetworkTailscaleRoute) },
                    )
                }
                item(key = "tile-wireguard") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_hub_wireguard),
                        value = if (wgUp == 0) stringResource(I18nR.string.net_hub_stat_wg_off)
                        else stringResource(I18nR.string.net_hub_wg_up, wgUp),
                        icon = Icons.lock_24px,
                        accent = TelosCyber.accentFor(2),
                        onClick = { backStack.add(NetworkWireguardRoute) },
                    )
                }
                item(key = "tile-blocklists") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_hub_blocklists),
                        value = stringResource(I18nR.string.net_hub_lists_n, listsOn.size),
                        icon = Icons.visibility_off_24px,
                        accent = TelosCyber.accentFor(3),
                        onClick = { backStack.add(NetworkBlocklistsRoute) },
                    )
                }
                item(key = "tile-logs") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_hub_logs),
                        value = stringResource(I18nR.string.net_hub_logs_sum_short),
                        icon = Icons.manage_search_24px,
                        accent = TelosCyber.accentFor(0),
                        onClick = { backStack.add(NetworkLogsRoute) },
                    )
                }
                item(key = "tile-scan") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_scan_title),
                        value = stringResource(I18nR.string.net_scan_subnet),
                        icon = Icons.manage_search_24px,
                        accent = TelosCyber.accentFor(1),
                        onClick = { backStack.add(de.mm20.launcher2.ui.network.NetworkScanRoute) },
                    )
                }
                item(key = "tile-wifi") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.telos_system_saved_wifi),
                        value = stringResource(I18nR.string.telos_system_reveal_wifi),
                        icon = Icons.wifi_24px,
                        accent = TelosCyber.accentFor(2),
                        onClick = { backStack.add(de.mm20.launcher2.ui.system.SavedWifiPasswordsRoute) },
                    )
                }
                item(key = "tile-settings") {
                    TelosCyberHubTile(
                        title = stringResource(I18nR.string.net_hub_settings),
                        value = stringResource(I18nR.string.net_hub_settings_sum_short),
                        icon = Icons.settings_24px,
                        accent = TelosCyber.accentFor(2),
                        onClick = { backStack.add(NetworkSettingsRoute) },
                    )
                }
                item(key = "safety", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(I18nR.string.net_hub_safety),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = UiSpacing.Small),
                    )
                    Spacer(Modifier.height(UiSpacing.Content))
                }
            }
    }
    if (showStopConfirmation) {
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { showStopConfirmation = false },
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.netui_a_stop_title)) } },
            text = { Text(stringResource(I18nR.string.netui_a_stop_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStopConfirmation = false
                        requested = false
                        permissionInFlight = false
                        engine.stop()
                    },
                    modifier = Modifier.heightIn(min = UiSpacing.TouchTarget),
                ) { Text(stringResource(I18nR.string.net_hub_stop)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showStopConfirmation = false },
                    modifier = Modifier.heightIn(min = UiSpacing.TouchTarget),
                ) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun NetworkShortcut(label: Int, icon: Int, onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(onClick = onClick, modifier = Modifier.heightIn(min = UiSpacing.TouchTarget)) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(label), Modifier.padding(start = 6.dp))
    }
}
