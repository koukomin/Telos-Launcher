package de.mm20.launcher2.ui.webapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import de.mm20.launcher2.webappshortcuts.webReaderText
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.compose.koinInject

/** No direct mode: every connection, including redirects, uses the selected local proxy. */
internal fun readerProxy(reader: WebReader?, torReady: Boolean, socksPort: Int, wg: LocalProxyState): Proxy? {
    val (type, port) = when (reader) {
        WebReader.Tor -> if (torReady) Proxy.Type.SOCKS to socksPort else return null
        WebReader.WireGuard -> {
            val endpoint = (wg as? LocalProxyState.Ready)?.endpoint ?: return null
            if (endpoint.host != "127.0.0.1") return null
            Proxy.Type.HTTP to endpoint.port
        }
        null -> return null
    }
    if (port !in 1..65535) return null
    return Proxy(type, InetSocketAddress("127.0.0.1", port))
}

internal fun readerCall(url: String, proxy: Proxy): okhttp3.Call {
    require(proxy.type() != Proxy.Type.DIRECT)
    val target = url.toHttpUrl()
    require(target.isHttps && target.username.isEmpty() && target.password.isEmpty())
    val client = OkHttpClient.Builder().proxy(proxy)
        .dns(object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> =
                if (hostname == "127.0.0.1") listOf(java.net.InetAddress.getByName(hostname))
                else throw java.net.UnknownHostException()
        })
        .followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(30, TimeUnit.SECONDS).build()
    return client.newCall(Request.Builder().url(target).build())
}

@Composable
internal fun ProtectedReader(pin: WebAppShortcut, onClose: () -> Unit) {
    val tor: TorController = koinInject()
    val wireguard: WireguardLocalProxy = koinInject()
    val status by tor.status.collectAsStateWithLifecycle()
    val tunnel by wireguard.state.collectAsStateWithLifecycle()
    val reader = WebReader.from(pin.rendererPackage)
    val proxy = readerProxy(reader, status == TorStatus.Ready, tor.socksPort, tunnel)
    var attempt by remember { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onClose) { Text(stringResource(I18nR.string.hc_close)) }
                TextButton(enabled = proxy != null, onClick = { attempt++ }) {
                    Text(stringResource(I18nR.string.hc_refresh))
                }
            }
            Text(reader?.network.orEmpty() + " · " + pin.label, style = MaterialTheme.typography.titleMedium)
            if (proxy == null) {
                Text(stringResource(I18nR.string.desktop_mode_display_not_connected))
                return@Column
            }
            key(pin.url, proxy, attempt) {
                var result by remember { mutableStateOf<String?>(null) }
                val scope = rememberCoroutineScope()
                DisposableEffect(Unit) {
                    val call = runCatching { readerCall(pin.url, proxy) }.getOrNull()
                    val job = scope.launch {
                        result = withContext(Dispatchers.IO) {
                            try {
                                call?.execute()?.use { response ->
                                    require(response.isSuccessful)
                                    val body = response.body
                                    require(body.contentType()?.type == "text")
                                    val source = body.source()
                                    require(!source.request(1_048_577L))
                                    webReaderText(body.string())
                                }.orEmpty()
                            } catch (_: Exception) { "" }
                        }
                    }
                    onDispose { call?.cancel(); job.cancel() }
                }
                when (val text = result) {
                    null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    "" -> Text(stringResource(I18nR.string.hc_failed_try_again))
                    else -> Text(text, Modifier.verticalScroll(rememberScrollState()))
                }
            }
        }
    }
}
