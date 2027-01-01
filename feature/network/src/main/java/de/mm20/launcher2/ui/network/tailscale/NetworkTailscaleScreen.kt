package de.mm20.launcher2.ui.network.tailscale

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.tailscale.TailscaleController
import de.mm20.launcher2.network.tailscale.TailscalePeer
import de.mm20.launcher2.network.tailscale.TailscaleSnapshot
import de.mm20.launcher2.ui.component.TelosCyberAppBarTitle
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.network.pollWhileStarted
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

private typealias Icons = de.mm20.launcher2.base.R.drawable

@Serializable
data object NetworkTailscaleRoute : NavKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkTailscaleScreen() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val controller: TailscaleController = koinInject()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var snap by remember { mutableStateOf<TailscaleSnapshot?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var onlineOnly by rememberSaveable { mutableStateOf(false) }
    var hideMullvad by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    suspend fun refresh() {
        try {
            snap = controller.snapshot()
            loadFailed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Keep the last good snapshot; only flag the failure.
            loadFailed = true
        }
    }
    LaunchedEffect(lifecycle, controller) {
        pollWhileStarted(lifecycle, 4_000L) { refresh() }
    }
    val status = snap
    val allPeers = status?.peers.orEmpty()
    val peers = androidx.compose.runtime.remember(allPeers, onlineOnly, hideMullvad, query) {
        val q = query.trim()
        allPeers
            .filter { !onlineOnly || it.online }
            .filter { !hideMullvad || !it.tags.any { t -> t.contains("mullvad", true) } }
            .filter {
                q.isBlank() || it.name.contains(q, true) || it.dnsName.contains(q, true) ||
                    it.os.contains(q, true) || it.ips.any { ip -> ip.contains(q, true) } ||
                    it.tags.any { tag -> tag.contains(q, true) }
            }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { TelosCyberAppBarTitle(stringResource(I18nR.string.net_ts_title)) },
                navigationIcon = {
                    IconButton(onClick = { backStack.removeLastOrNull() }) {
                        Icon(painterResource(Icons.arrow_back_24px), stringResource(I18nR.string.close))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = virtualAppPopup()),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                if (status == null && !loadFailed) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Text(stringResource(I18nR.string.netui_c_ts_loading), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (loadFailed) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(I18nR.string.netui_c_ts_load_error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        TextButton(
                            onClick = { scope.launch { refresh() } },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(I18nR.string.netui_c_retry)) }
                    }
                }
                if (status != null) Text(
                    when (status.note) {
                        "missing-app" -> stringResource(I18nR.string.net_ts_need_app)
                        "offline" -> stringResource(I18nR.string.net_ts_offline)
                        "no-api" -> stringResource(I18nR.string.net_ts_no_api)
                        else -> stringResource(
                            if (status.running) I18nR.string.net_ts_running else I18nR.string.net_ts_idle,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status?.running == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                status?.selfIp?.let { ip ->
                    TextButton(
                        // Toast confirms the copy without echoing the address on screen.
                        onClick = {
                            controller.copy(ip)
                            Toast.makeText(context, context.getString(I18nR.string.netui_c_copied), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(I18nR.string.net_ts_self_ip, ip))
                    }
                }
                status?.selfDns?.takeIf { it.isNotBlank() }?.let { dns ->
                    Text(dns, style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        enabled = status?.installed == true && (!status.running || status.note == "no-api"),
                        onClick = { controller.connect(); scope.launch { delay(800); refresh() } },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(stringResource(I18nR.string.net_ts_connect)) }
                    FilledTonalButton(
                        enabled = status?.running == true,
                        // Disconnect cuts peer reachability: confirm first.
                        onClick = { confirmDisconnect = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(stringResource(I18nR.string.net_ts_disconnect)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        enabled = status?.running == true,
                        onClick = { controller.useExitNode() },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(stringResource(I18nR.string.net_ts_exit)) }
                    FilledTonalButton(
                        onClick = { controller.openApp() },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(stringResource(I18nR.string.net_ts_open_app)) }
                }
                if (status?.installed == false) {
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.tailscale.ipn"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(I18nR.string.net_ts_install)) }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(100) },
                    label = { Text(stringResource(I18nR.string.netui_c_ts_search)) },
                    singleLine = true,
                    trailingIcon = if (query.isEmpty()) null else {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(painterResource(Icons.close_24px), stringResource(I18nR.string.netui_c_clear_search))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                FilterSwitchRow(stringResource(I18nR.string.net_ts_online_only), onlineOnly) { onlineOnly = it }
                FilterSwitchRow(stringResource(I18nR.string.net_ts_hide_mullvad), hideMullvad) { hideMullvad = it }
            }
            if (status != null && peers.isEmpty()) {
                item {
                    Text(
                        stringResource(
                            if (allPeers.isEmpty()) I18nR.string.netui_c_ts_no_peers
                            else I18nR.string.netui_c_no_results,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
            items(peers, key = { it.dnsName.ifBlank { it.ips.joinToString() } + it.name }) { peer ->
                PeerRow(
                    peer,
                    onCopy = {
                        controller.copy(it)
                        Toast.makeText(context, context.getString(I18nR.string.netui_c_copied), Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(stringResource(I18nR.string.netui_c_ts_disconnect_title)) },
            text = { Text(stringResource(I18nR.string.netui_c_ts_disconnect_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDisconnect = false
                        controller.disconnect()
                        scope.launch { delay(800); refresh() }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(I18nR.string.net_ts_disconnect), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}

@Composable
private fun FilterSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch) { onCheckedChange(it) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun PeerRow(peer: TailscalePeer, onCopy: (String) -> Unit) {
    ListItem(
        supportingContent = {
            Column {
                if (peer.dnsName.isNotBlank()) Text(peer.dnsName, style = MaterialTheme.typography.bodySmall)
                Text(peer.ips.joinToString(), style = MaterialTheme.typography.bodySmall)
                val bits = buildList {
                    if (peer.online) add(stringResource(I18nR.string.net_ts_peer_online))
                    if (peer.os.isNotBlank()) add(peer.os)
                    if (peer.exitNode) add(stringResource(I18nR.string.net_ts_peer_exit))
                    if (peer.tags.isNotEmpty()) add(peer.tags.joinToString())
                }
                if (bits.isNotEmpty()) Text(bits.joinToString(" · "), style = MaterialTheme.typography.labelSmall)
            }
        },
        trailingContent = {
            val address = peer.ips.firstOrNull() ?: peer.dnsName
            IconButton(onClick = { onCopy(address) }, enabled = address.isNotBlank()) {
                Icon(
                    painterResource(Icons.content_copy_24px),
                    stringResource(
                        I18nR.string.netui_c_ts_copy_peer,
                        peer.name.ifBlank { peer.dnsName.ifBlank { address } },
                    ),
                )
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) { Text(peer.name.ifBlank { peer.dnsName.ifBlank { peer.ips.firstOrNull().orEmpty() } }) }
}
