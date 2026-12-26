package de.mm20.launcher2.network.vpn

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.os.SystemClock
import android.provider.Settings
import de.mm20.launcher2.network.NetState
import de.mm20.launcher2.network.NetworkEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ExternalVpnDnsSync { Keep, Auto, NextDns }

/** Snapshot of an active external Android VPN (e.g. Surfshark, ProtonVPN, Mullvad). */
data class ExternalVpnState(
    val active: Boolean = false,
    val isTelosOwnVpn: Boolean = false,
    val interfaceName: String? = null,
    val packageName: String? = null,
    val appName: String? = null,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val perInterfaceStats: Boolean = false,
    val dropAlertEnabled: Boolean = false,
    val droppedAlertActive: Boolean = false,
    val torrentKillSwitchEnabled: Boolean = false,
    val torrentKillSwitchEngaged: Boolean = false,
    val autoResumeTelosVpn: Boolean = false,
    val dnsSyncMode: ExternalVpnDnsSync = ExternalVpnDnsSync.Keep,
) {
    /** True when a third-party VPN owns Android's single VpnService slot. */
    val isExternalActive: Boolean get() = active && !isTelosOwnVpn
}

/** Pure, unit-testable helpers for external VPN detection, parsing, and throughput math. */
object ExternalVpnParser {
    private val knownVpnPackages = mapOf(
        "com.surfshark.vpnclient.android" to "Surfshark",
        "ch.protonvpn.android" to "Proton VPN",
        "net.mullvad.mullvadvpn" to "Mullvad VPN",
        "com.wireguard.android" to "WireGuard",
        "com.tailscale.ipn" to "Tailscale",
        "com.nordvpn.android" to "NordVPN",
        "net.ivpn.client" to "IVPN",
        "com.expressvpn.vpn" to "ExpressVPN",
        "com.windscribe.vpn" to "Windscribe",
        "org.torproject.android" to "Orbot",
        "com.cloudflare.onedotonedotonedotone" to "Cloudflare WARP",
    )

    private val packageRegex = Regex("""(?:package|owner|pkg|always_on_vpn_app)[=:\s]+([a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+)""")

    fun detectKnownVpnName(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return knownVpnPackages[packageName.trim()]
    }

    /** Extracts a VPN package name from dumpsys / settings output, ignoring system/android placeholders. */
    fun parseDumpsysVpnPackage(output: String?): String? {
        if (output.isNullOrBlank()) return null
        val trimmed = output.trim()
        if (trimmed.matches(Regex("""^[a-zA-Z0-9_]+(\.[a-zA-Z0-9_]+)+$""")) &&
            trimmed != "null" && trimmed != "none"
        ) {
            return trimmed
        }
        val match = packageRegex.find(trimmed)?.groupValues?.getOrNull(1)
        return match?.takeIf { it != "null" && it != "none" && it != "android" }
    }

    fun computeThroughput(
        prevRx: Long,
        prevTx: Long,
        curRx: Long,
        curTx: Long,
        elapsedMs: Long,
    ): Pair<Long, Long> {
        if (elapsedMs <= 0L || prevRx < 0L || prevTx < 0L || curRx < prevRx || curTx < prevTx) {
            return 0L to 0L
        }
        val rxRate = ((curRx - prevRx) * 1000L) / elapsedMs
        val txRate = ((curTx - prevTx) * 1000L) / elapsedMs
        return rxRate.coerceAtLeast(0L) to txRate.coerceAtLeast(0L)
    }

    fun evaluateDropAlert(wasExternalActive: Boolean, isExternalActive: Boolean, alertEnabled: Boolean): Boolean {
        return alertEnabled && wasExternalActive && !isExternalActive
    }

    /**
     * Parses `/proc/net/dev` for a specific tunnel interface (e.g. `tun0`) and returns `(rxBytes, txBytes)`.
     * Returns null when the interface is absent or the file is unreadable.
     */
    fun parseProcNetDev(content: String?, interfaceName: String): Pair<Long, Long>? {
        if (content.isNullOrBlank() || interfaceName.isBlank()) return null
        val target = interfaceName.trim()
        for (line in content.lineSequence()) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val iface = line.substring(0, colon).trim()
            if (iface != target) continue
            val cols = line.substring(colon + 1).trim().split(Regex("\\s+"))
            if (cols.size < 10) return null
            val rx = cols[0].toLongOrNull() ?: return null
            val tx = cols[8].toLongOrNull() ?: return null
            return rx to tx
        }
        return null
    }

    fun shouldAutoResumeTelosVpn(
        wasExternalActive: Boolean,
        isExternalActive: Boolean,
        telosWasActiveBeforeExternal: Boolean,
        autoResumeEnabled: Boolean,
    ): Boolean = autoResumeEnabled && wasExternalActive && !isExternalActive && telosWasActiveBeforeExternal
}

/**
 * Passive monitor for external Android VPNs (`NetworkCapabilities.TRANSPORT_VPN`).
 * Never calls `VpnService.prepare` or interferes with any active third-party VPN tunnel.
 */
class ExternalVpnMonitor(
    private val context: Context,
    private val engine: NetworkEngine,
) {
    private val appContext = context.applicationContext
    private val cm = appContext.getSystemService(ConnectivityManager::class.java)
    private val prefs = appContext.getSharedPreferences("telos_external_vpn", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(
        ExternalVpnState(
            dropAlertEnabled = prefs.getBoolean(KEY_DROP_ALERT, false),
            torrentKillSwitchEnabled = prefs.getBoolean(KEY_TORRENT_KILL_SWITCH, false),
            autoResumeTelosVpn = prefs.getBoolean(KEY_AUTO_RESUME_TELOS, false),
            dnsSyncMode = runCatching {
                ExternalVpnDnsSync.valueOf(prefs.getString(KEY_DNS_SYNC, ExternalVpnDnsSync.Keep.name)!!)
            }.getOrDefault(ExternalVpnDnsSync.Keep),
        ),
    )
    val state: StateFlow<ExternalVpnState> = _state.asStateFlow()

    @Volatile private var telosWasActiveBeforeExternal = false

    private val vpnNetworks = LinkedHashMap<Network, LinkProperties?>()
    private var registered = false
    private var trafficJob: Job? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            synchronized(this@ExternalVpnMonitor) {
                vpnNetworks[network] = cm?.getLinkProperties(network)
            }
            refreshState()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            synchronized(this@ExternalVpnMonitor) {
                vpnNetworks[network] = linkProperties
            }
            refreshState()
        }

        override fun onLost(network: Network) {
            synchronized(this@ExternalVpnMonitor) {
                vpnNetworks.remove(network)
            }
            refreshState()
        }
    }

    init {
        start()
    }

    fun start() {
        if (registered || cm == null) return
        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm.registerNetworkCallback(request, callback)
            registered = true
            seedInitialVpn()
        }
    }

    fun setDropAlertEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DROP_ALERT, enabled).apply()
        _state.update {
            it.copy(
                dropAlertEnabled = enabled,
                droppedAlertActive = if (!enabled) false else it.droppedAlertActive,
            )
        }
    }

    fun dismissDropAlert() {
        _state.update { it.copy(droppedAlertActive = false, torrentKillSwitchEngaged = false) }
    }

    fun setTorrentKillSwitchEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TORRENT_KILL_SWITCH, enabled).apply()
        _state.update {
            it.copy(
                torrentKillSwitchEnabled = enabled,
                torrentKillSwitchEngaged = if (!enabled) false else it.torrentKillSwitchEngaged,
            )
        }
    }

    fun setAutoResumeTelosVpn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_RESUME_TELOS, enabled).apply()
        _state.update { it.copy(autoResumeTelosVpn = enabled) }
    }

    fun setDnsSyncMode(mode: ExternalVpnDnsSync) {
        prefs.edit().putString(KEY_DNS_SYNC, mode.name).apply()
        _state.update { it.copy(dnsSyncMode = mode) }
    }

    private fun seedInitialVpn() {
        val networks = cm?.allNetworks.orEmpty()
        synchronized(this) {
            for (n in networks) {
                val caps = cm?.getNetworkCapabilities(n) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    vpnNetworks[n] = cm.getLinkProperties(n)
                }
            }
        }
        refreshState()
    }

    private fun refreshState() {
        val activeLink: LinkProperties? = synchronized(this) { vpnNetworks.values.firstOrNull() }
        val hasVpn = synchronized(this) { vpnNetworks.isNotEmpty() }
        val telosOwn = engine.state.value is NetState.On || engine.state.value is NetState.Starting
        val isExternalNow = hasVpn && !telosOwn
        val prevExternal = _state.value.isExternalActive
        if (telosOwn && !isExternalNow) {
            telosWasActiveBeforeExternal = true
        }
        val dropped = ExternalVpnParser.evaluateDropAlert(prevExternal, isExternalNow, _state.value.dropAlertEnabled)
        val killSwitchTriggered = ExternalVpnParser.evaluateDropAlert(
            prevExternal,
            isExternalNow,
            _state.value.torrentKillSwitchEnabled,
        )
        val shouldResumeTelos = ExternalVpnParser.shouldAutoResumeTelosVpn(
            wasExternalActive = prevExternal,
            isExternalActive = isExternalNow,
            telosWasActiveBeforeExternal = telosWasActiveBeforeExternal,
            autoResumeEnabled = _state.value.autoResumeTelosVpn,
        )
        if (shouldResumeTelos) {
            telosWasActiveBeforeExternal = false
            runCatching { engine.start() }
        }
        val pkg = if (isExternalNow) resolveActiveVpnPackage() else null
        val appName = pkg?.let { resolveAppName(it) }

        _state.update { cur ->
            cur.copy(
                active = hasVpn,
                isTelosOwnVpn = telosOwn,
                interfaceName = activeLink?.interfaceName?.takeIf { it.isNotBlank() } ?: if (hasVpn) "tun0" else null,
                packageName = pkg,
                appName = appName,
                droppedAlertActive = if (isExternalNow) false else (cur.droppedAlertActive || dropped),
                torrentKillSwitchEngaged = if (isExternalNow) false else (cur.torrentKillSwitchEngaged || killSwitchTriggered),
                rxBytesPerSec = if (isExternalNow) cur.rxBytesPerSec else 0L,
                txBytesPerSec = if (isExternalNow) cur.txBytesPerSec else 0L,
            )
        }
        updateTrafficLoop(isExternalNow)
    }

    private fun updateTrafficLoop(run: Boolean) {
        if (!run) {
            trafficJob?.cancel()
            trafficJob = null
            return
        }
        if (trafficJob?.isActive == true) return
        trafficJob = scope.launch {
            fun sampleBytes(): Triple<Long, Long, Boolean> {
                val iface = _state.value.interfaceName ?: "tun0"
                val procText = runCatching { java.io.File("/proc/net/dev").readText() }.getOrNull()
                val ifaceBytes = ExternalVpnParser.parseProcNetDev(procText, iface)
                return if (ifaceBytes != null) {
                    Triple(ifaceBytes.first, ifaceBytes.second, true)
                } else {
                    Triple(TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes(), false)
                }
            }
            var (prevRx, prevTx, _) = sampleBytes()
            var prevTime = SystemClock.elapsedRealtime()
            while (isActive && _state.value.isExternalActive) {
                delay(1500L)
                val (curRx, curTx, isPerIface) = sampleBytes()
                val now = SystemClock.elapsedRealtime()
                val (rxRate, txRate) = ExternalVpnParser.computeThroughput(prevRx, prevTx, curRx, curTx, now - prevTime)
                prevRx = curRx
                prevTx = curTx
                prevTime = now
                _state.update {
                    it.copy(
                        rxBytesPerSec = rxRate,
                        txBytesPerSec = txRate,
                        totalRxBytes = curRx.coerceAtLeast(0L),
                        totalTxBytes = curTx.coerceAtLeast(0L),
                        perInterfaceStats = isPerIface,
                    )
                }
            }
        }
    }

    private fun resolveActiveVpnPackage(): String? {
        // 1. Check Android always_on_vpn_app setting (readable without root/Shizuku on many builds)
        val alwaysOn = runCatching {
            Settings.Secure.getString(appContext.contentResolver, "always_on_vpn_app")
        }.getOrNull()
        ExternalVpnParser.parseDumpsysVpnPackage(alwaysOn)?.takeIf { it != appContext.packageName }?.let { return it }

        // 2. Fallback: check installed known VPN clients if only one is installed
        val pm = appContext.packageManager
        val knownInstalled = listOf(
            "com.surfshark.vpnclient.android",
            "ch.protonvpn.android",
            "net.mullvad.mullvadvpn",
            "com.wireguard.android",
            "com.tailscale.ipn",
            "com.nordvpn.android",
            "net.ivpn.client",
        ).filter { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
        return knownInstalled.singleOrNull()
    }

    private fun resolveAppName(packageName: String): String {
        ExternalVpnParser.detectKnownVpnName(packageName)?.let { return it }
        return runCatching {
            val info = appContext.packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            appContext.packageManager.getApplicationLabel(info).toString()
        }.getOrElse {
            runCatching {
                @Suppress("DEPRECATION")
                val info = appContext.packageManager.getApplicationInfo(packageName, 0)
                appContext.packageManager.getApplicationLabel(info).toString()
            }.getOrDefault(packageName)
        }
    }

    companion object {
        private const val KEY_DROP_ALERT = "drop_alert_enabled"
        private const val KEY_TORRENT_KILL_SWITCH = "torrent_kill_switch_enabled"
        private const val KEY_AUTO_RESUME_TELOS = "auto_resume_telos_vpn"
        private const val KEY_DNS_SYNC = "dns_sync_mode"
    }
}
