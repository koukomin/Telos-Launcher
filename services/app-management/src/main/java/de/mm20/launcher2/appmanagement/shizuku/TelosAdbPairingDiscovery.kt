package de.mm20.launcher2.appmanagement.shizuku

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentLinkedQueue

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
    @Volatile
    private var running = false
    @Volatile
    private var pendingResolve: NsdServiceInfo? = null
    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val resolveLock = Any()

    private val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) = Unit
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.w(TAG, "NSD start failed type=$serviceType code=$errorCode")
            running = false
        }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            if (!running) return
            synchronized(resolveLock) {
                if (pendingResolve == null) resolve(serviceInfo)
                else resolveQueue.add(serviceInfo)
            }
        }
    }

    private val resolveListener = object : NsdManager.ResolveListener {
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            Log.w(TAG, "NSD resolve failed ${serviceInfo.serviceName} code=$errorCode")
            drain()
        }
        override fun onServiceResolved(resolved: NsdServiceInfo) {
            if (running) emit(resolved)
            drain()
        }
    }

    private fun resolve(info: NsdServiceInfo) {
        pendingResolve = info
        try {
            nsd?.resolveService(info, resolveListener)
        } catch (error: Exception) {
            Log.w(TAG, "NSD resolve threw ${info.serviceName}", error)
            drain()
        }
    }

    private fun drain() {
        synchronized(resolveLock) {
            pendingResolve = null
            if (!running) {
                resolveQueue.clear()
                return
            }
            val next = resolveQueue.poll() ?: return
            resolve(next)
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
        if (running) return
        if (Build.VERSION.SDK_INT >= 37 &&
            contextApp.checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "ACCESS_LOCAL_NETWORK denied; mDNS skipped")
            return
        }
        running = true
        val started = runCatching {
            nsd?.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            true
        }.getOrDefault(false)
        if (!started) running = false
    }

    fun stop() {
        if (!running) return
        running = false
        synchronized(resolveLock) {
            resolveQueue.clear()
            pendingResolve = null
        }
        runCatching { nsd?.stopServiceDiscovery(listener) }
    }

    companion object {
        const val TYPE = "_adb-tls-pairing._tcp"
        private const val TAG = "TelosAdbMdns"
    }
}
