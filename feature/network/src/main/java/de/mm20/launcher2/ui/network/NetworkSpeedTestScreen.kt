package de.mm20.launcher2.ui.network

import de.mm20.launcher2.ui.component.virtualAppPopup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import de.mm20.launcher2.ui.layout.UiSpacing
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.speedtest.LibreSpeedServer
import de.mm20.launcher2.network.speedtest.LibreSpeedTestClient
import de.mm20.launcher2.network.speedtest.NetworkSpeedTestPhase
import de.mm20.launcher2.network.speedtest.NetworkSpeedTestResult
import de.mm20.launcher2.network.speedtest.SpeedTestProgress
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.text.NumberFormat
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Serializable
data object NetworkSpeedTestRoute : NavKey

@Composable
fun NetworkSpeedTestScreen() {
    val client = remember { LibreSpeedTestClient() }
    val scope = rememberCoroutineScope()
    var customUrl by rememberSaveable { mutableStateOf("") }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var servers by remember { mutableStateOf(emptyList<LibreSpeedServer>()) }
    var selectedServer by remember { mutableStateOf<LibreSpeedServer?>(null) }
    var showServerPicker by remember { mutableStateOf(false) }
    var serverQuery by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<NetworkSpeedTestResult?>(null) }
    var progress by remember { mutableStateOf<SpeedTestProgress?>(null) }
    var activeServer by remember { mutableStateOf<LibreSpeedServer?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    var testing by remember { mutableStateOf(false) }
    var loadingServers by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var downloadSamples by remember { mutableStateOf(emptyList<Float>()) }
    var uploadSamples by remember { mutableStateOf(emptyList<Float>()) }
    val busy = testing || loadingServers
    val automatic = selectedServer == null && customUrl.isBlank()

    PreferenceScreen(title = {
        Text(stringResource(I18nR.string.nsp_title), Modifier.padding(horizontal = UiSpacing.Content))
    }) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(UiSpacing.Content),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
                ) {
                    val mode = when {
                        customUrl.isNotBlank() -> activeServer?.name ?: stringResource(I18nR.string.nsp_server_url)
                        activeServer != null -> activeServer!!.name
                        selectedServer != null -> selectedServer!!.name
                        else -> stringResource(I18nR.string.wallpaper_content_auto)
                    }
                    val phaseLabel = when (progress?.phase) {
                        NetworkSpeedTestPhase.PING -> I18nR.string.nsp_ping
                        NetworkSpeedTestPhase.DOWNLOAD -> I18nR.string.nsp_download
                        NetworkSpeedTestPhase.UPLOAD -> I18nR.string.nsp_upload
                        null -> if (busy) I18nR.string.nsp_load_servers else null
                    }
                    SpeedTestPanel(result, progress, mode, phaseLabel)
                    if (downloadSamples.size >= 2 || uploadSamples.size >= 2) {
                        Column(
                            Modifier.fillMaxWidth().telosTechSurface().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                val downloadLabel = stringResource(I18nR.string.nsp_download)
                                val uploadLabel = stringResource(I18nR.string.nsp_upload)
                                Text(
                                    "● $downloadLabel", color = TelosCyber.NeonCyan,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.clearAndSetSemantics { contentDescription = downloadLabel },
                                )
                                Text(
                                    "● $uploadLabel", color = TelosCyber.NeonMagenta,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.clearAndSetSemantics { contentDescription = uploadLabel },
                                )
                            }
                            SpeedTestSparklineGraph(downloadSamples = downloadSamples, uploadSamples = uploadSamples)
                        }
                    }
                    if (phaseLabel != null && progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (busy) {
                        OutlinedButton(
                            onClick = { job?.cancel() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.nsp_cancel))
                        }
                    } else {
                        Button(
                            onClick = {
                                if (busy) return@Button
                                val fixedServer = if (customUrl.isNotBlank()) {
                                    LibreSpeedTestClient.customServer(customUrl)
                                } else selectedServer
                                if (!automatic && fixedServer == null) {
                                    error = I18nR.string.nsp_invalid_url
                                    return@Button
                                }
                                testing = true
                                result = null
                                error = null
                                progress = null
                                activeServer = null
                                downloadSamples = emptyList()
                                uploadSamples = emptyList()
                                job = scope.launch {
                                    try {
                                        val server = fixedServer ?: client.selectAutomaticServer()
                                        activeServer = server
                                        result = client.run(server) { p ->
                                            progress = p
                                            when (p.phase) {
                                                NetworkSpeedTestPhase.DOWNLOAD -> p.downloadMbps?.toFloat()?.takeIf { it >= 0f }?.let {
                                                    downloadSamples = (downloadSamples + it).takeLast(48)
                                                }
                                                NetworkSpeedTestPhase.UPLOAD -> p.uploadMbps?.toFloat()?.takeIf { it >= 0f }?.let {
                                                    uploadSamples = (uploadSamples + it).takeLast(48)
                                                }
                                                else -> {}
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        error = I18nR.string.nsp_error
                                    } finally {
                                        testing = false
                                        progress = null
                                        if (result == null) activeServer = null
                                    }
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = UiSpacing.TouchTarget),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TelosCyber.NeonCyan, contentColor = Color.Black,
                            ),
                        ) {
                            Icon(painterResource(BaseR.drawable.speed_24px), null)
                            Text(stringResource(I18nR.string.nsp_run), Modifier.padding(start = 8.dp))
                        }
                    }
                    error?.let {
                        Text(
                            stringResource(it),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                        )
                    }
                    if (automatic) {
                        Text(stringResource(I18nR.string.nsp_auto_disclosure), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(stringResource(I18nR.string.nsp_privacy), style = MaterialTheme.typography.bodySmall)
                    val optionsState = stringResource(
                        if (showOptions) I18nR.string.netui_a_expanded else I18nR.string.netui_a_collapsed
                    )
                    TextButton(
                        onClick = { showOptions = !showOptions },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = UiSpacing.TouchTarget)
                            .semantics { stateDescription = optionsState },
                    ) {
                        Text(stringResource(I18nR.string.preference_category_advanced))
                    }
                    if (showOptions) {
                        Column(Modifier.telosTechSurface().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!automatic) {
                                TextButton(enabled = !busy, onClick = {
                                    customUrl = ""
                                    selectedServer = null
                                    activeServer = null
                                    result = null
                                    error = null
                                }) { Text(stringResource(I18nR.string.wallpaper_content_auto)) }
                            }
                            OutlinedTextField(
                                value = customUrl,
                                onValueChange = {
                                    customUrl = it
                                    activeServer = null
                                    result = null
                                    error = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(stringResource(I18nR.string.nsp_server_url)) },
                                placeholder = { Text("https://speed.example/backend/") },
                                singleLine = true,
                                enabled = !busy,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            )
                            OutlinedButton(enabled = !busy, onClick = {
                                if (busy) return@OutlinedButton
                                loadingServers = true
                                error = null
                                job = scope.launch {
                                    try {
                                        servers = client.loadPublicServers().distinctBy { it.pingUrl }
                                        if (servers.isNotEmpty()) { serverQuery = ""; showServerPicker = true }
                                        else error = I18nR.string.nsp_error
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        error = I18nR.string.nsp_error
                                    } finally {
                                        loadingServers = false
                                    }
                                }
                            }) { Text(stringResource(I18nR.string.nsp_select_server)) }
                        }
                    }
                }
            }
        }
    }

    if (showServerPicker) {
        TelosDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { showServerPicker = false },
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.nsp_select_server)) } },
            text = {
                val filteredServers = remember(servers, serverQuery) {
                    val needle = serverQuery.trim()
                    if (needle.isEmpty()) servers
                    else servers.filter { it.name.contains(needle, ignoreCase = true) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.Small)) {
                    OutlinedTextField(
                        value = serverQuery,
                        onValueChange = { serverQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(I18nR.string.netui_a_server_search)) },
                        singleLine = true,
                    )
                    if (filteredServers.isEmpty()) {
                        Text(
                            stringResource(I18nR.string.netui_a_server_search_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(filteredServers, key = { it.pingUrl.toString() }) { server ->
                                TextButton(
                                    onClick = {
                                        selectedServer = server
                                        customUrl = ""
                                        result = null
                                        activeServer = null
                                        error = null
                                        showServerPicker = false
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = UiSpacing.TouchTarget),
                                ) {
                                    Text(
                                        server.name,
                                        Modifier.fillMaxWidth(),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showServerPicker = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun SpeedTestPanel(
    result: NetworkSpeedTestResult?,
    progress: SpeedTestProgress?,
    server: String,
    phaseLabel: Int?,
) {
    val number = remember { NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 } }
    val context = LocalContext.current
    val download = result?.downloadMbps ?: progress?.downloadMbps
    val upload = result?.uploadMbps ?: progress?.uploadMbps
    val rate = if (progress?.phase == NetworkSpeedTestPhase.UPLOAD) upload else download
    val accent = if (progress?.phase == NetworkSpeedTestPhase.UPLOAD) TelosCyber.NeonGreen else TelosCyber.NeonCyan
    val mbps = { value: Double? ->
        value?.let { context.getString(I18nR.string.netui_a_mbps, number.format(it)) } ?: "—"
    }
    val ms = { value: Long? ->
        value?.let { context.getString(I18nR.string.netui_a_ms, number.format(it)) } ?: "—"
    }
    Column(
        Modifier.fillMaxWidth().telosTechSurface(borderColor = accent).padding(UiSpacing.Content),
        verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
    ) {
        Text(
            stringResource(I18nR.string.nsp_selected_server, server),
            style = MaterialTheme.typography.labelLarge,
        )
        SpeedTestGauge(rate, mbps(rate), accent)
        if (phaseLabel != null) {
            Text(
                stringResource(phaseLabel),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (progress != null) {
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth(), color = accent)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 300.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
            val metrics: List<Pair<Int, String>> = listOf(
                I18nR.string.nsp_download to mbps(download), I18nR.string.nsp_upload to mbps(upload),
                I18nR.string.nsp_ping to ms(result?.pingMs ?: progress?.pingMs),
                I18nR.string.nsp_jitter to ms(result?.jitterMs ?: progress?.jitterMs),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                metrics.chunked(if (wide) 2 else 1).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.forEach { (label, value) ->
                            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                                Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
                                Text(value, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
