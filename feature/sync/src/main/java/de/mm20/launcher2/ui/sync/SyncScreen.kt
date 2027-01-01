package de.mm20.launcher2.ui.sync

import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.TelosSurfaceTokens
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.TelosCyberSectionLabel
import de.mm20.launcher2.ui.component.telosTechSurface
import androidx.compose.ui.res.stringResource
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
        SyncDashboard()
    }
}

@Composable
fun DesktopPairingScreen() {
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TelosCyberSectionLabel(stringResource(I18nR.string.desktop_lan_pair_android_title), accent = telosAccentFor(1))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .telosTechSurface(borderColor = telosAccentFor(1), shape = MaterialTheme.shapes.large)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !pairBusy,
                    onClick = {
                        scope.launch {
                            pairBusy = true
                            pairMsg = null
                            val payload = DesktopLanPairClient.parseUri(pairUri)
                                ?: DesktopLanPairClient.PairPayload(
                                    code = DesktopLanPairClient.normalizeCode(pairCode),
                                    host = pairHost.trim(),
                                    port = pairPort.toIntOrNull() ?: DesktopLanPairClient.DEFAULT_PORT,
                                )
                            val result = DesktopLanPairClient.pair(context, payload)
                            if (result.isSuccess) {
                                paired = true
                                pairMsg = context.getString(I18nR.string.desktop_lan_pair_paired)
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
                    color = readableTechTextColor(
                        TelosSurfaceTokens.cardOpaque(),
                        telosAccentFor(1),
                        MaterialTheme.colorScheme.onSurface,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            pairMsg?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
