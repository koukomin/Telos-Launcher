package de.mm20.launcher2.appmanagement.shizuku

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import java.net.Inet4Address
import java.net.InetAddress
import java.util.ArrayDeque

/**
 * Finds wireless-debugging mDNS listeners (`_adb-tls-pairing._tcp` or `_adb-tls-connect._tcp`).
 * Resolves one service at a time: NsdManager refuses a second resolve on API 30–33.
 */
@RequiresApi(Build.VERSION_CODES.R)
internal class TelosAdbPairingDiscovery(
    context: Context,
    private val serviceType: String = TYPE,
    private val onFound: (host: String, port: Int) -> Unit,
) {
    private val contextApp = context.applicationContext
    private val nsd = contextApp.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val handler = Handler(Looper.getMainLooper())
    private val resolveLock = Any()
    private var discovery: Discovery? = null
    private var pending: Resolution? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()

    private inner class Discovery : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) = Unit
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.w(TAG, "NSD start failed type=$serviceType code=$errorCode")
            synchronized(resolveLock) {
                if (discovery === this) stop()
            }
        }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            synchronized(resolveLock) {
                if (discovery !== this) return
                if (resolveQueue.size >= MAX_QUEUED_SERVICES) return
                resolveQueue.addLast(serviceInfo)
                resolveNext()
            }
        }
    }

    // Keep a listener per request: a callback for a stopped discovery or timed-out resolve
    // must never clear the newer request or change its pairing endpoint.
    private inner class Resolution(val info: NsdServiceInfo) : NsdManager.ResolveListener {
        val timeout = Runnable {
            synchronized(resolveLock) {
                if (pending === this) requestStop()
            }
        }
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            Log.w(TAG, "NSD resolve failed ${serviceInfo.serviceName} code=$errorCode")
            finish(this)
        }
        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
            finish(this, serviceInfo)
        }
        override fun onResolutionStopped(serviceInfo: NsdServiceInfo) {
            finish(this)
        }
        override fun onStopResolutionFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            // The framework may still own the resolve. Let its normal callback release the queue.
            Log.w(TAG, "NSD resolve cancellation failed code=$errorCode")
        }
    }

    // Called with resolveLock held. Older Android has no public cancellation API, so keep its
    // one-at-a-time behavior rather than starting another resolve behind the framework's back.
    private fun Resolution.requestStop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { nsd?.stopServiceResolution(this) }.onFailure {
                Log.w(TAG, "Could not cancel NSD resolution", it)
            }
        }
    }

    private fun resolveNext() {
        val manager = nsd ?: return
        while (discovery != null && pending == null) {
            val request = Resolution(resolveQueue.pollFirst() ?: return)
            pending = request
            try {
                manager.resolveService(request.info, request)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    handler.postDelayed(request.timeout, RESOLVE_TIMEOUT_MS)
                }
            } catch (error: Exception) {
                Log.w(TAG, "NSD resolve threw ${request.info.serviceName}", error)
                pending = null
            }
        }
    }

    private fun finish(request: Resolution, response: NsdServiceInfo? = null) {
        synchronized(resolveLock) {
            if (pending !== request) return
            handler.removeCallbacks(request.timeout)
            pending = null
            if (discovery == null) return
            if (response != null) emit(response)
            resolveNext()
        }
    }

    private fun emit(resolved: NsdServiceInfo) {
        val port = resolved.port
        if (port !in 1..65535) return
        val host = preferredHost(resolved) ?: return
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return
        val isLocal = address.isLoopbackAddress || address.isSiteLocalAddress || address.isAnyLocalAddress ||
            host == "127.0.0.1" || host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.") ||
            runCatching { java.net.NetworkInterface.getByInetAddress(address) != null }.getOrDefault(false)
        if (!isLocal) return
        onFound(host, port)
    }

    private fun preferredHost(resolved: NsdServiceInfo): String? {
        val addresses = buildList {
            if (Build.VERSION.SDK_INT >= 34) {
                resolved.hostAddresses.orEmpty().forEach { add(it) }
            }
            resolved.host?.let { add(it) }
        }
        val ipv4 = addresses.firstOrNull { it is Inet4Address }
        return (ipv4 ?: addresses.firstOrNull())?.hostAddress?.substringBefore('%')
    }

    fun start() {
        val manager = nsd ?: return
        if (Build.VERSION.SDK_INT >= 37 &&
            contextApp.checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "ACCESS_LOCAL_NETWORK denied; mDNS skipped")
            return
        }
        synchronized(resolveLock) {
            if (discovery != null) return
            val session = Discovery()
            discovery = session
            runCatching { manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, session) }
                .onFailure { discovery = null }
        }
    }

    fun stop() {
        synchronized(resolveLock) {
            val session = discovery ?: return
            discovery = null
            resolveQueue.clear()
            pending?.let {
                handler.removeCallbacks(it.timeout)
                it.requestStop()
            }
            pending = null
            runCatching { nsd?.stopServiceDiscovery(session) }
        }
    }

    companion object {
        const val TYPE = "_adb-tls-pairing._tcp"
        private const val MAX_QUEUED_SERVICES = 32
        private const val RESOLVE_TIMEOUT_MS = 8_000L
        private const val TAG = "TelosAdbMdns"
    }
}
