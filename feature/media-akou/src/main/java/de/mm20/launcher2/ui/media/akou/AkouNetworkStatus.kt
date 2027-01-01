package de.mm20.launcher2.ui.media.akou

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

internal enum class AkouNetworkStatus { Online, Offline, Unverified, Unknown }

internal fun classifyAkouNetwork(hasNetwork: Boolean, hasInternet: Boolean, validated: Boolean): AkouNetworkStatus =
    when {
        !hasNetwork || !hasInternet -> AkouNetworkStatus.Offline
        validated -> AkouNetworkStatus.Online
        else -> AkouNetworkStatus.Unverified
    }

/** Network capability is only a local hint, never a promise that the recognition endpoint is reachable. */
internal fun akouNetworkStatus(context: Context): AkouNetworkStatus = try {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    if (manager == null) AkouNetworkStatus.Unknown
    else {
        val network = manager.activeNetwork
        val capabilities = network?.let(manager::getNetworkCapabilities)
        if (network != null && capabilities == null) AkouNetworkStatus.Unknown
        else classifyAkouNetwork(
            network != null,
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
        )
    }
} catch (_: SecurityException) {
    AkouNetworkStatus.Unknown
}

@Composable
internal fun rememberAkouNetworkStatus(context: Context): MutableState<AkouNetworkStatus> {
    val app = context.applicationContext
    val status = remember(app) { mutableStateOf(akouNetworkStatus(app)) }
    DisposableEffect(app) {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val handler = Handler(Looper.getMainLooper())
        var observing = true
        val update = Runnable { if (observing) status.value = akouNetworkStatus(app) }
        val callback = object : ConnectivityManager.NetworkCallback() {
            // Defer capability queries until outside the callback to avoid a stale network snapshot.
            override fun onAvailable(network: Network) { handler.post(update) }
            override fun onLost(network: Network) { handler.post(update) }
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                handler.post(update)
            }
        }
        val registered = try {
            manager?.registerDefaultNetworkCallback(callback, handler)
            manager != null
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
        status.value = akouNetworkStatus(app)
        onDispose {
            observing = false
            if (registered) runCatching { manager?.unregisterNetworkCallback(callback) }
            handler.removeCallbacks(update)
        }
    }
    return status
}
