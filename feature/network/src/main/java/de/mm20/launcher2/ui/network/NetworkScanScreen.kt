package de.mm20.launcher2.ui.network
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.network.scanner.DiscoveredHost
import de.mm20.launcher2.network.scanner.NetworkScannerClient
import de.mm20.launcher2.network.scanner.PingResult
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object NetworkScanRoute : NavKey

@Composable
fun NetworkScanScreen() {
    val scope = rememberCoroutineScope()
    val scanner = remember { NetworkScannerClient() }

    var bypassVpnForLan by rememberSaveable { mutableStateOf(true) }

    // Subnet Scan State
    var isScanningSubnet by remember { mutableStateOf(false) }
    var scannedCount by remember { mutableStateOf(0) }
    var totalToScan by remember { mutableStateOf(254) }
    var foundHosts by remember { mutableStateOf(emptyList<DiscoveredHost>()) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    // Guards against stale callbacks from a stopped/restarted scan overwriting newer state.
    var scanGeneration by remember { mutableIntStateOf(0) }
    var scanCompleted by remember { mutableStateOf(false) }
    var scanStopped by remember { mutableStateOf(false) }
    var scanFailed by remember { mutableStateOf(false) }
    var wifiFeedback by remember { mutableStateOf<String?>(null) }
    var wifiFailed by remember { mutableStateOf(false) }
    val wifiAppliedTemplate = stringResource(I18nR.string.netui_b_scan_wifi_applied, "%s")

    // Ping State
    var pingTarget by rememberSaveable { mutableStateOf("") }
    var isPinging by remember { mutableStateOf(false) }
    var pingResult by remember { mutableStateOf<PingResult?>(null) }
    var pingError by remember { mutableStateOf<String?>(null) }
    var pingFailedGeneric by remember { mutableStateOf(false) }

    fun startPing() {
        val target = pingTarget.trim()
        if (target.isEmpty() || isPinging) return
        pingTarget = target
        isPinging = true
        pingError = null
        pingFailedGeneric = false
        pingResult = null
        scope.launch {
            try {
                val res = scanner.ping(target, count = 4, bypassVpn = bypassVpnForLan)
                pingResult = res
                if (res.packetsReceived == 0) pingError = target
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pingFailedGeneric = true
            } finally {
                isPinging = false
            }
        }
    }

    PreferenceScreen(title = {
        Text(stringResource(I18nR.string.net_scan_title), Modifier.padding(horizontal = 16.dp))
    }) {
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Intro Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painterResource(de.mm20.launcher2.base.R.drawable.ic_app_network_fg),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                stringResource(I18nR.string.net_scan_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            stringResource(I18nR.string.net_scan_intro),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Bypass VPN Toggle
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = bypassVpnForLan,
                                enabled = !isScanningSubnet && !isPinging,
                                role = Role.Switch,
                            ) { bypassVpnForLan = it }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(I18nR.string.net_scan_bypass_vpn),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                stringResource(I18nR.string.net_scan_bypass_vpn_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // The row owns the toggle semantics/touch target; the switch is visual only.
                        Switch(
                            checked = bypassVpnForLan,
                            onCheckedChange = null,
                            enabled = !isScanningSubnet && !isPinging,
                        )
                    }
                }

                // Subnet Scan Controls
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(I18nR.string.net_scan_subnet),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = {
                                    if (isScanningSubnet) {
                                        scanGeneration++
                                        scanJob?.cancel()
                                        scanJob = null
                                        isScanningSubnet = false
                                        scanStopped = true
                                        scanCompleted = false
                                    } else {
                                        val generation = ++scanGeneration
                                        isScanningSubnet = true
                                        scannedCount = 0
                                        totalToScan = 254
                                        foundHosts = emptyList()
                                        scanCompleted = false
                                        scanStopped = false
                                        scanFailed = false
                                        scanJob = scope.launch {
                                            try {
                                                val results = scanner.scanSubnet(
                                                    onProgress = { sc, tot, _ ->
                                                        if (generation == scanGeneration) {
                                                            scannedCount = sc
                                                            totalToScan = tot
                                                        }
                                                    },
                                                    onHostFound = { host ->
                                                        if (generation == scanGeneration) {
                                                            foundHosts = (foundHosts + host).distinctBy { it.ip }
                                                        }
                                                    },
                                                    bypassVpn = bypassVpnForLan,
                                                )
                                                if (generation == scanGeneration) {
                                                    foundHosts = results.distinctBy { it.ip }
                                                    scanCompleted = true
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                if (generation == scanGeneration) scanFailed = true
                                            } finally {
                                                if (generation == scanGeneration) {
                                                    isScanningSubnet = false
                                                    scanJob = null
                                                }
                                            }
                                        }
                                    }
                                },
                            ) {
                                Text(
                                    stringResource(if (isScanningSubnet) I18nR.string.net_scan_stop else I18nR.string.net_scan_start)
                                )
                            }
                        }

                        if (isScanningSubnet) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LinearProgressIndicator(
                                    progress = { if (totalToScan > 0) scannedCount.toFloat() / totalToScan else 0f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    stringResource(I18nR.string.net_scan_scanning, scannedCount, totalToScan, foundHosts.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Scan outcome: announced once (polite), unlike per-address progress updates.
                when {
                    scanFailed -> Text(
                        stringResource(I18nR.string.netui_b_scan_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    scanStopped -> Text(
                        stringResource(I18nR.string.netui_b_scan_stopped),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    scanCompleted && foundHosts.isEmpty() -> Text(
                        stringResource(I18nR.string.netui_b_scan_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    scanCompleted -> Text(
                        pluralStringResource(I18nR.plurals.netui_b_scan_completed, foundHosts.size, foundHosts.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                // Discovered Hosts List + Live Latency Chart
                if (foundHosts.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .telosTechSurface()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val avgLatency = remember(foundHosts) {
                            foundHosts.map { it.latencyMs }.average().toLong()
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(I18nR.string.net_scan_found_devices, foundHosts.size),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                text = stringResource(I18nR.string.netui_b_scan_avg_latency, avgLatency),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        NetworkScanLatencyChart(hosts = foundHosts)
                    }
                    foundHosts.forEach { host -> key(host.ip) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .telosTechSurface(
                                    borderColor = if (host.isGateway) TelosCyber.NeonCyan else MaterialTheme.colorScheme.outlineVariant,
                                )
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    host.ip,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (host.isGateway) {
                                        Text(
                                            stringResource(I18nR.string.net_scan_gateway),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    Text(
                                        stringResource(I18nR.string.netui_b_scan_latency_ms, host.latencyMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        // Token color for text contrast; the chart keeps the neon coding.
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            if (host.hostname.isNotBlank()) {
                                Text(
                                    host.hostname,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            host.macAddress?.let { mac ->
                                Text(
                                    host.vendor?.let { vendor ->
                                        stringResource(I18nR.string.netui_b_scan_mac_vendor, mac, vendor)
                                    } ?: stringResource(I18nR.string.netui_b_scan_mac, mac),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            if (host.openPorts.isNotEmpty()) {
                                Text(
                                    stringResource(I18nR.string.net_scan_open_ports, host.openPorts.joinToString()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    } }
                }

                Spacer(Modifier.height(8.dp))

                // Quintz Wi-Fi Band Steering & BSSID Pinning
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(I18nR.string.netui_b_scan_wifi_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = stringResource(I18nR.string.netui_b_scan_wifi_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val prefer5 = stringResource(I18nR.string.netui_b_scan_prefer_5ghz)
                            val prefer6 = stringResource(I18nR.string.netui_b_scan_prefer_6ghz)
                            OutlinedButton(
                                onClick = {
                                    wifiFeedback = null
                                    wifiFailed = false
                                    scope.launch {
                                        try {
                                            val applied = de.mm20.launcher2.network.impl.WifiMeshRoamer.setBandPreference(de.mm20.launcher2.network.impl.WifiMeshRoamer.BandPreference.Prefer5GHz)
                                            if (applied) wifiFeedback = wifiAppliedTemplate.replace("%s", prefer5)
                                            else wifiFailed = true
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            wifiFailed = true
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text(prefer5) }
                            OutlinedButton(
                                onClick = {
                                    wifiFeedback = null
                                    wifiFailed = false
                                    scope.launch {
                                        try {
                                            val applied = de.mm20.launcher2.network.impl.WifiMeshRoamer.setBandPreference(de.mm20.launcher2.network.impl.WifiMeshRoamer.BandPreference.Prefer6GHz)
                                            if (applied) wifiFeedback = wifiAppliedTemplate.replace("%s", prefer6)
                                            else wifiFailed = true
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            wifiFailed = true
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text(prefer6) }
                        }
                    }
                }

                wifiFeedback?.let { feedback ->
                    Text(
                        feedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (wifiFailed) {
                    Text(
                        stringResource(I18nR.string.netui_b_scan_wifi_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                // Ping Section
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(I18nR.string.net_ping_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )

                        OutlinedTextField(
                            value = pingTarget,
                            onValueChange = {
                                pingTarget = it
                                pingError = null
                                pingFailedGeneric = false
                            },
                            label = { Text(stringResource(I18nR.string.net_ping_target_hint)) },
                            singleLine = true,
                            enabled = !isPinging,
                            isError = pingError != null || pingFailedGeneric,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go,
                            ),
                            keyboardActions = KeyboardActions(onGo = { startPing() }),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Button(
                            onClick = { startPing() },
                            enabled = pingTarget.isNotBlank() && !isPinging,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            if (isPinging) {
                                CircularProgressIndicator(
                                    Modifier.size(16.dp).clearAndSetSemantics {},
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(I18nR.string.netui_b_ping_running))
                            } else {
                                Text(stringResource(I18nR.string.net_ping_start))
                            }
                        }

                        pingResult?.let { res ->
                            val resolved = res.resolvedIp ?: res.target
                            if (res.packetsReceived > 0) {
                                Text(
                                    stringResource(
                                        I18nR.string.net_ping_result,
                                        res.target,
                                        resolved,
                                        res.packetsReceived,
                                        res.packetsSent,
                                        res.minLatencyMs ?: 0,
                                        res.avgLatencyMs ?: 0,
                                        res.maxLatencyMs ?: 0,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                        }

                        pingError?.let { err ->
                            Text(
                                stringResource(I18nR.string.net_ping_failed, err),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        if (pingFailedGeneric) {
                            Text(
                                stringResource(I18nR.string.netui_b_ping_failed_generic),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkScanLatencyChart(hosts: List<DiscoveredHost>) {
    val visible = remember(hosts) { hosts.sortedBy { it.latencyMs }.take(24) }
    val maxLatency = (visible.maxOfOrNull { it.latencyMs } ?: 1L).coerceAtLeast(10L).toFloat()
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val chartDescription = if (visible.isEmpty()) {
        ""
    } else {
        stringResource(
            I18nR.string.netui_b_scan_chart_description,
            visible.size,
            visible.map { it.latencyMs }.average().toLong(),
            visible.minOf { it.latencyMs },
            visible.maxOf { it.latencyMs },
        )
    }
    androidx.compose.foundation.Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .semantics { contentDescription = chartDescription },
    ) {
        val count = visible.size.coerceAtLeast(1)
        val gap = 4.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceIn(4.dp.toPx(), 24.dp.toPx())
        visible.forEachIndexed { idx, host ->
            val x = idx * (barWidth + gap)
            val fraction = (host.latencyMs / maxLatency).coerceIn(0.12f, 1f)
            val barHeight = size.height * fraction
            val color = when {
                host.latencyMs < 15 -> TelosCyber.NeonGreen
                host.latencyMs < 50 -> TelosCyber.NeonCyan
                host.latencyMs < 120 -> TelosCyber.NeonOrange
                else -> TelosCyber.NeonMagenta
            }
            drawRoundRect(
                color = trackColor,
                topLeft = androidx.compose.ui.geometry.Offset(x, 0f),
                size = androidx.compose.ui.geometry.Size(barWidth, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
            drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(x, size.height - barHeight),
                size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
        }
    }
}
