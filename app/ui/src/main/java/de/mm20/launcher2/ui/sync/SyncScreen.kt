package de.mm20.launcher2.ui.sync

import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.content.Context
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosTechSurface
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.component.VirtualAppWindow
import de.mm20.launcher2.ui.desktopsync.DesktopLanPairClient
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object SyncRoute : NavKey

@Composable
fun SyncScreen() {
    VirtualAppWindow {
        DesktopPairingScreen()
    }
}

@Composable
internal fun DesktopPairingScreen(
    pair: suspend (Context, DesktopLanPairClient.PairPayload) -> Result<DesktopLanPairClient.PairResult> =
        { context, payload -> DesktopLanPairClient.pair(context, payload) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pairUri by remember { mutableStateOf("") }
    var pairHost by remember { mutableStateOf("") }
    var pairPort by remember { mutableStateOf(DesktopLanPairClient.DEFAULT_PORT.toString()) }
    var pairCode by remember { mutableStateOf("") }
    var pairMsg by remember { mutableStateOf<String?>(null) }
    var pairBusy by remember { mutableStateOf(false) }
    var paired by remember { mutableStateOf(DesktopLanPairClient.storedToken(context) != null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .telosTechSurface(borderColor = TelosCyber.NeonGreen)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(I18nR.string.desktop_lan_pair_android_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(I18nR.string.desktop_lan_pair_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = pairUri,
                onValueChange = {
                    pairUri = it
                    DesktopLanPairClient.parseUri(it)?.let { payload ->
                        pairHost = payload.host
                        pairPort = payload.port.toString()
                        pairCode = payload.code
                    }
                },
                label = { Text(stringResource(I18nR.string.desktop_lan_pair_qr_uri)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pairHost,
                onValueChange = { pairHost = it },
                label = { Text(stringResource(I18nR.string.desktop_lan_pair_host)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pairPort,
                onValueChange = { pairPort = it.filter { ch -> ch.isDigit() }.take(5) },
                label = { Text(stringResource(I18nR.string.desktop_lan_pair_port)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pairCode,
                onValueChange = { pairCode = DesktopLanPairClient.normalizeCode(it) },
                label = { Text(stringResource(I18nR.string.desktop_lan_pair_code)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !pairBusy,
                    onClick = {
                        scope.launch {
                            pairBusy = true
                            pairMsg = null
                            val payload = pairingPayload(pairUri, pairHost, pairPort, pairCode)
                            val result = pair(context, payload)
                            if (result.isSuccess) {
                                paired = true
                            } else {
                                pairMsg = context.getString(I18nR.string.desktop_lan_pair_failed)
                            }
                            pairBusy = false
                        }
                    },
                ) { Text(stringResource(I18nR.string.desktop_lan_pair_connect)) }
                OutlinedButton(
                    enabled = !pairBusy && paired,
                    onClick = {
                        scope.launch {
                            pairBusy = true
                            val result = DesktopLanPairClient.fetchDesktopBundle(context)
                            pairMsg = if (result.isSuccess) {
                                context.getString(I18nR.string.desktop_lan_pair_fetch_ok)
                            } else {
                                context.getString(I18nR.string.desktop_lan_pair_failed)
                            }
                            pairBusy = false
                        }
                    },
                ) { Text(stringResource(I18nR.string.desktop_lan_pair_fetch_bundle)) }
            }
            if (paired) {
                Text(
                    stringResource(I18nR.string.desktop_lan_pair_paired),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            pairMsg?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}


/** The editable fields are the submitted values; retain TLS from a valid pasted URI. */
internal fun pairingPayload(uri: String, host: String, port: String, code: String) =
    DesktopLanPairClient.PairPayload(
        code = DesktopLanPairClient.normalizeCode(code),
        host = host.trim(),
        port = port.toIntOrNull() ?: DesktopLanPairClient.DEFAULT_PORT,
        tls = DesktopLanPairClient.parseUri(uri)?.tls ?: false,
    )
