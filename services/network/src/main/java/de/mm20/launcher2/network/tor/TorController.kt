package de.mm20.launcher2.network.tor

import android.content.BroadcastReceiver
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.celzero.firestack.intra.Intra
import com.celzero.firestack.intra.Tunnel
import de.mm20.launcher2.network.api.EngineComponent
import de.mm20.launcher2.network.api.NetworkSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.torproject.jni.TorService
import java.net.InetAddress
import java.net.ServerSocket

enum class TorStatus { Off, Waiting, Starting, Ready, Unavailable }

/** An active listener lifetime, independent of port reuse across reconnects. */
data class TorSocksSession(val port: Int, val sessionId: Long)

/** Tor shares Telos' excluded UID; its relay sockets never loop through our VPN. */
class TorController internal constructor(private val context: Context, private val settings: NetworkSettings) : EngineComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableStatus = MutableStateFlow(TorStatus.Off)
    val status: StateFlow<TorStatus> = mutableStatus
    private val mutableProgress = MutableStateFlow(0)
    val progress: StateFlow<Int> = mutableProgress
    private val mutableError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = mutableError
    private var nextStartAt = 0L
    @Volatile var ready = false
        private set
    @Volatile private var requested = false
    private var tunnel: Tunnel? = null
    private var service: TorService? = null
    private var bound = false
    private var monitor: Job? = null
    private var dnsPort = 0
    @Volatile private var registeredPort = 0
    private val mutableSocksSession = MutableStateFlow<TorSocksSession?>(null)
    val socksSession: StateFlow<TorSocksSession?> = mutableSocksSession
    private var socksSessionId = 0L
    private var observingErrors = false
    private val errorReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TorService.ACTION_ERROR ||
                intent.getStringExtra(TorService.EXTRA_SERVICE_PACKAGE_NAME) != context.packageName) return
            unavailable(IllegalStateException(intent.getStringExtra(Intent.EXTRA_TEXT) ?: TorStatus.Unavailable.name))
            // The native thread can stop while Android still holds this binding.
            releaseBinding()
        }
    }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (!bound) return
            service = (binder as? TorService.LocalBinder)?.service
            if (service == null) onNullBinding(name)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // Android may reconnect a temporarily disconnected service on the same binding.
            service = null
            unavailable()
        }

        override fun onBindingDied(name: ComponentName?) {
            unavailable()
            releaseBinding()
        }

        override fun onNullBinding(name: ComponentName?) {
            unavailable()
            releaseBinding()
        }
    }

    /** Permanent binding failures must release the record before the next bounded retry. */
    private fun releaseBinding() {
        service = null
        registeredPort = 0
        if (bound) {
            bound = false
            runCatching { context.unbindService(connection) }
        }
    }

    /** Called without blocking a DNS callback. The first request is blocked; the app may retry. */
    fun requestForOnion() {
        if (settings.current.torEnabled && settings.current.torAutoStart) requested = true
    }

    override suspend fun onTunnelConnected(tunnel: Tunnel) = withContext(Dispatchers.Main.immediate) {
        shutdown()
        this@TorController.tunnel = tunnel
        requested = settings.current.torWasActive
        if (!settings.current.torEnabled) return@withContext
        ContextCompat.registerReceiver(context, errorReceiver, IntentFilter(TorService.ACTION_ERROR), ContextCompat.RECEIVER_NOT_EXPORTED)
        observingErrors = true
        mutableStatus.value = TorStatus.Waiting
        monitor = scope.launch {
            while (isActive) {
                val config = settings.current
                if (!config.torEnabled) {
                    unavailable()
                } else if (requested || config.torSystemDefault || !config.torAutoStart || config.torAppIds.isNotEmpty()) {
                    if (!bound && android.os.SystemClock.elapsedRealtime() >= nextStartAt) startService()
                    val tor = service
                    val port = tor?.socksPort ?: 0
                    val phase = try {
                        withContext(Dispatchers.IO) { tor?.getInfo("status/bootstrap-phase") }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (error: Exception) { unavailable(error); null }
                    if (service !== tor) continue
                    mutableProgress.value = TorPolicy.bootstrapProgress(phase)
                    val bootstrapped = mutableProgress.value == 100
                    if (port > 0 && bootstrapped) {
                        try {
                            if (registeredPort != port) {
                                withContext(Dispatchers.IO) {
                                    tunnel.proxies.addProxy(TorPolicy.PROXY, "socks5://127.0.0.1:$port")
                                    Intra.addDNSProxy(tunnel, TorPolicy.DNS, "127.0.0.1:$dnsPort")
                                }
                                if (service !== tor) continue
                                registeredPort = port
                            }
                            ready = true
                            if (mutableSocksSession.value?.port != port) {
                                mutableSocksSession.value = TorSocksSession(port, ++socksSessionId)
                            }
                            mutableStatus.value = TorStatus.Ready
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (error: Exception) { unavailable(error) }
                    } else {
                        if (ready) unavailable()
                    }
                }
                delay(if (ready) 2_000L else 250L)
            }
        }
    }

    private fun startService() {
        try {
            nextStartAt = android.os.SystemClock.elapsedRealtime() + 30_000L
            mutableError.value = null
            mutableStatus.value = TorStatus.Starting
            settings.update { it.copy(torWasActive = true) }
            settings.flush()
            dnsPort = freePort()
            val socks = freePort()
            val bridgeExtra = if (settings.current.torBridgesEnabled) {
                val custom = settings.current.torBridgesConfig.trim()
                if (custom.isNotBlank()) {
                    "UseBridges 1\n$custom\n"
                } else {
                    "UseBridges 1\nClientTransportPlugin snowflake exec obfs4proxy\nBridge snowflake 192.0.2.3:1 2B280B23E1107BB62AB65691D116D2A7228B35F9 url=https://snowflake-broker.torproject.net/ front=cdn.sstatic.net ice=stun:stun.l.google.com:19302,stun:stun.voiparound.com:3478\n"
                }
            } else ""

            // TorService supplies its private control socket and cookie authentication separately.
            TorService.getTorrc(context).writeText(
                "SocksPort 127.0.0.1:$socks IsolateDestAddr\nDNSPort 127.0.0.1:$dnsPort\nHTTPTunnelPort 0\n" +
                    "AutomapHostsOnResolve 1\nAutomapHostsSuffixes .onion\n" +
                    "VirtualAddrNetworkIPv4 ${TorPolicy.VIRTUAL_V4}\nVirtualAddrNetworkIPv6 ${TorPolicy.VIRTUAL_V6}\n" +
                    "ClientOnly 1\nAvoidDiskWrites 1\nUseEntryGuards 1\nNumEntryGuards 2\n" +
                    "CircuitBuildTimeout 10\nLearnCircuitBuildTimeout 1\nDormantCanceledByStartup 1\n" +
                    bridgeExtra
            )
            bound = context.bindService(Intent(context, TorService::class.java), connection, Context.BIND_AUTO_CREATE)
            if (!bound) unavailable()
        } catch (error: Exception) { unavailable(error) }
        catch (error: LinkageError) { unavailable(error) }
    }

    private fun unavailable(error: Throwable? = null) {
        mutableSocksSession.value = null
        ready = false
        if (error != null) mutableError.value = error.message ?: error.javaClass.simpleName
        mutableStatus.value = TorStatus.Unavailable
        try { tunnel?.closeConns("") } catch (_: Exception) { }
    }

    override suspend fun onTunnelDisconnected() = withContext(Dispatchers.Main.immediate) { shutdown() }

    private fun shutdown() {
        mutableSocksSession.value = null
        ready = false
        monitor?.cancel()
        monitor = null
        if (observingErrors) runCatching { context.unregisterReceiver(errorReceiver) }
        observingErrors = false
        releaseBinding()
        tunnel = null
        nextStartAt = 0
        mutableProgress.value = 0
        mutableError.value = null
        mutableStatus.value = TorStatus.Off
    }

    private fun freePort() = ServerSocket(0, 0, InetAddress.getLoopbackAddress()).use { it.localPort }
}
