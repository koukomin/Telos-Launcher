package de.mm20.launcher2.ui.webapp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.api.LocalProxyState
import de.mm20.launcher2.network.api.WireguardLocalProxy
import de.mm20.launcher2.network.tor.TorController
import de.mm20.launcher2.network.tor.TorStatus
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.search.WebReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

@Composable
internal fun ProtectedReader(pin: WebAppShortcut, onClose: () -> Unit) {
    val tor: TorController = koinInject()
    val wireguard: WireguardLocalProxy = koinInject()
    val status by tor.status.collectAsStateWithLifecycle()
    val tunnel by wireguard.state.collectAsStateWithLifecycle()
    val reader = WebReader.from(pin.rendererPackage)
    val proxy = readerProxy(reader, status == TorStatus.Ready, tor.socksPort, tunnel)
    val profile = (tunnel as? LocalProxyState.Ready)?.configId.takeIf { reader == WebReader.WireGuard }
    fun routeIsCurrent(): Boolean {
        val activeTunnel = wireguard.state.value
        val activeProxy = readerProxy(reader, tor.status.value == TorStatus.Ready, tor.socksPort, activeTunnel)
        return proxy != null && activeProxy == proxy &&
            (reader != WebReader.WireGuard || (activeTunnel as? LocalProxyState.Ready)?.configId == profile)
    }
    Surface(Modifier.fillMaxSize()) {
        if (proxy == null) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                TextButton(onClick = onClose) { Text(stringResource(I18nR.string.hc_close)) }
                Text(stringResource(I18nR.string.desktop_mode_display_not_connected))
            }
        } else {
            // History, displayed content and pending calls belong to this specific ready route.
            key(pin.key, pin.url, proxy, profile) {
                val history = remember { mutableStateListOf(pin.url) }
                var attempt by remember { mutableIntStateOf(0) }
                fun back() {
                    if (history.size > 1) history.removeAt(history.lastIndex) else onClose()
                }
                BackHandler { back() }
                Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { back() }) {
                            Text(stringResource(if (history.size > 1) I18nR.string.hc_back else I18nR.string.hc_close))
                        }
                        TextButton(onClick = { attempt++ }) { Text(stringResource(I18nR.string.hc_refresh)) }
                    }
                    key(history.last(), attempt) {
                        val url = history.last()
                        var loading by remember { mutableStateOf(true) }
                        var page by remember { mutableStateOf<ReaderPage?>(null) }
                        val scope = rememberCoroutineScope()
                        DisposableEffect(Unit) {
                            val call = try {
                                if (routeIsCurrent()) readerCall(url, proxy) else null
                            } catch (_: IllegalArgumentException) {
                                null
                            }
                            val job = scope.launch {
                                val result = withContext(Dispatchers.IO) { call?.readPage() }
                                if (routeIsCurrent()) page = result
                                loading = false
                            }
                            onDispose { call?.cancel(); job.cancel() }
                        }
                        val result = page
                        when {
                            loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            result == null -> Text(stringResource(I18nR.string.hc_failed_try_again))
                            else -> ReaderContent(result, reader?.network.orEmpty() + " · " + pin.label, onOpen = { link ->
                                if (routeIsCurrent()) {
                                    if (history.size == 50) history.removeAt(1)
                                    history.add(link.url.toString())
                                }
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderContent(page: ReaderPage, title: String, onOpen: (ReaderLink) -> Unit) {
    var showLinks by remember { mutableStateOf(page.text.isBlank()) }
    key(showLinks) {
        LazyColumn {
            item {
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            if (page.links.isNotEmpty() && page.text.isNotBlank()) {
                item {
                    TextButton(onClick = { showLinks = !showLinks }) {
                        Text(stringResource(if (showLinks) I18nR.string.ermis_text_view else I18nR.string.preference_category_links))
                    }
                }
            }
            if (showLinks) {
                items(page.links, key = { it.url.toString() }) { link ->
                    TextButton(onClick = { onOpen(link) }, modifier = Modifier.fillMaxWidth()) {
                        Text(link.label)
                    }
                }
            } else {
                item {
                    SelectionContainer { Text(page.text) }
                }
            }
        }
    }
}
