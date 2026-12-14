package de.mm20.launcher2.ui.network.tailscale

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.tailscale.TailscaleController
import de.mm20.launcher2.network.tailscale.TailscalePeer
import de.mm20.launcher2.network.tailscale.TailscaleSnapshot
import de.mm20.launcher2.ui.component.TelosCyber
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
    var onlineOnly by remember { mutableStateOf(false) }
    var hideMullvad by remember { mutableStateOf(false) }

    suspend fun refresh() {
        snap = try {
            controller.snapshot()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
    LaunchedEffect(lifecycle, controller) {
        pollWhileStarted(lifecycle, 4_000L) { refresh() }
    }
    val status = snap
    val peers = status?.peers.orEmpty()
        .filter { !onlineOnly || it.online }
        .filter { !hideMullvad || !it.tags.any { t -> t.contains("mullvad", true) } }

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
                Text(
                    when (status?.note) {
                        "missing-app" -> stringResource(I18nR.string.net_ts_need_app)
                        "offline" -> stringResource(I18nR.string.net_ts_offline)
                        "no-api" -> stringResource(I18nR.string.net_ts_no_api)
                        else -> stringResource(
                            if (status?.running == true) I18nR.string.net_ts_running else I18nR.string.net_ts_idle,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status?.running == true) TelosCyber.NeonGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                status?.selfIp?.let { ip ->
                    TextButton(onClick = { controller.copy(ip); Toast.makeText(context, ip, Toast.LENGTH_SHORT).show() }) {
                        Text(stringResource(I18nR.string.net_ts_self_ip, ip))
                    }
                }
                status?.selfDns?.takeIf { it.isNotBlank() }?.let { dns ->
                    Text(dns, style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = { controller.connect(); scope.launch { delay(800); refresh() } }) {
                        Text(stringResource(I18nR.string.net_ts_connect))
                    }
                    FilledTonalButton(onClick = { controller.disconnect(); scope.launch { delay(800); refresh() } }) {
                        Text(stringResource(I18nR.string.net_ts_disconnect))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = { controller.useExitNode() }) {
                        Text(stringResource(I18nR.string.net_ts_exit))
                    }
                    FilledTonalButton(onClick = { controller.openApp() }) {
                        Text(stringResource(I18nR.string.net_ts_open_app))
                    }
                }
                if (status?.installed == false) {
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.tailscale.ipn"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }) { Text(stringResource(I18nR.string.net_ts_install)) }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(I18nR.string.net_ts_online_only), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = onlineOnly, onCheckedChange = { onlineOnly = it })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(I18nR.string.net_ts_hide_mullvad), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = hideMullvad, onCheckedChange = { hideMullvad = it })
                }
            }
            items(peers, key = { it.dnsName.ifBlank { it.ips.joinToString() } + it.name }) { peer ->
                PeerRow(peer, onCopy = { controller.copy(it) })
            }
        }
    }
}

@Composable
private fun PeerRow(peer: TailscalePeer, onCopy: (String) -> Unit) {
    ListItem(
        headlineContent = { Text(peer.name.ifBlank { peer.dnsName.ifBlank { peer.ips.firstOrNull().orEmpty() } }) },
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
            IconButton(onClick = { onCopy(peer.ips.firstOrNull() ?: peer.dnsName) }) {
                Icon(painterResource(Icons.content_copy_24px), stringResource(I18nR.string.net_ts_copy))
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    )
}
