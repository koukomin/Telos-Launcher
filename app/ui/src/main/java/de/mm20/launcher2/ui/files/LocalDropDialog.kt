package de.mm20.launcher2.ui.files

import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import de.mm20.launcher2.files.LocalDropServer
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.comms.encodeQr
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.util.concurrent.atomic.AtomicReference

internal data class LocalDropSelection(val folder: String, val paths: List<String>)

@Composable
internal fun LocalDropDialog(selection: LocalDropSelection, onDismiss: () -> Unit, onReceived: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onArrival by rememberUpdatedState(onReceived)
    val session = remember(selection) { AtomicReference<LocalDropServer?>() }
    var initialized by remember(selection) { mutableStateOf(false) }
    var link by remember(selection) { mutableStateOf("") }
    var pin by remember(selection) { mutableStateOf("") }
    var qr by remember(selection) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var transfer by remember(selection) { mutableLongStateOf(0) }
    var speed by remember(selection) { mutableLongStateOf(0) }
    var snippet by remember(selection) { mutableStateOf<String?>(null) }

    val permission = "android.permission.ACCESS_LOCAL_NETWORK"
    var hasLanAccess by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 37 ||
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
    }
    val requestLan = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLanAccess = granted
        initialized = !granted
    }
    LaunchedEffect(Unit) { if (!hasLanAccess) requestLan.launch(permission) }

    fun stop() {
        session.getAndSet(null)?.close()
        onDismiss()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stop() }
    LaunchedEffect(selection, hasLanAccess) {
        if (!hasLanAccess) return@LaunchedEffect
        val connectivity = checkNotNull(context.getSystemService(ConnectivityManager::class.java))
        var callback: ConnectivityManager.NetworkCallback? = null
        try {
            val started = withContext(Dispatchers.IO) {
                val (wifi, address) = wifiLink(connectivity) ?: return@withContext null
                val storage = Environment.getExternalStorageDirectory().canonicalFile
                val folder = publicLocalFile(selection.folder, storage) ?: return@withContext null
                val files = selection.paths.map { publicLocalFile(it, storage) ?: return@withContext null }
                val server = LocalDropServer(address.address as Inet4Address, address.prefixLength, files, folder,
                    onText = { scope.launch { snippet = it } },
                    onReceived = { scope.launch { onArrival() } },
                )
                session.set(server)
                val observer = object : ConnectivityManager.NetworkCallback() {
                    override fun onLost(lost: Network) { if (lost == wifi) server.close() }
                    override fun onLinkPropertiesChanged(changed: Network, properties: LinkProperties) {
                        if (changed == wifi && address !in properties.linkAddresses) server.close()
                    }
                }
                connectivity.registerNetworkCallback(
                    NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(),
                    observer,
                )
                callback = observer
                if (connectivity.getLinkProperties(wifi)?.linkAddresses?.contains(address) != true) server.close()
                Triple(server.url, server.pinDisplay, encodeQr(server.url, 400))
            }
            initialized = true
            if (started == null) return@LaunchedEffect
            link = started.first
            pin = started.second
            qr = started.third
            val active = session.get() ?: return@LaunchedEffect
            while (!active.isClosed) {
                delay(1_000)
                val total = active.bytesTransferred
                speed = (total - transfer).coerceAtLeast(0)
                transfer = total
            }
            pin = ""
            link = ""
            qr = null
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            initialized = true
            link = ""
            pin = ""
            qr = null
        } finally {
            callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
            session.getAndSet(null)?.close()
        }
    }

    AlertDialog(
        onDismissRequest = ::stop,
        containerColor = virtualAppPopup(),
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(stringResource(I18nR.string.localdrop_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (link.isNotEmpty()) {
                    Text(stringResource(I18nR.string.localdrop_explanation))
                    qr?.let { Image(it.asImageBitmap(), stringResource(I18nR.string.hc_qr_code), Modifier.size(160.dp)) }
                    SelectionContainer { Text(link) }
                    TelosDotMatrixText(pin)
                    TelosDotMatrixText("${transfer / 1024} KiB · ${speed / 1024} KiB/s")
                    snippet?.let { SelectionContainer { Text(it.take(4096)) } }
                } else if (initialized) {
                    Text(stringResource(I18nR.string.localdrop_unavailable))
                } else {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            }
        },
        confirmButton = { TextButton(onClick = ::stop) { Text(stringResource(I18nR.string.hc_stop)) } },
    )
}

private fun wifiLink(manager: ConnectivityManager): Pair<Network, LinkAddress>? {
    for (network in manager.allNetworks) {
        val capabilities = manager.getNetworkCapabilities(network) ?: continue
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
        val address = manager.getLinkProperties(network)?.linkAddresses?.firstOrNull {
            val ip = it.address
            ip is Inet4Address && (ip.isSiteLocalAddress || ip.isLinkLocalAddress)
        } ?: continue
        return network to address
    }
    return null
}

private fun publicLocalFile(path: String, storage: File): File? {
    val file = File(path).canonicalFile
    if (File(path).absoluteFile != file || !file.path.startsWith(storage.path + File.separator) && file != storage) return null
    if (file != storage && file.relativeTo(storage).invariantSeparatorsPath.substringBefore('/') == "Android") return null
    return file
}
