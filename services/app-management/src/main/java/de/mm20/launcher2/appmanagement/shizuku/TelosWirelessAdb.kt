/* SPDX-License-Identifier: GPL-3.0-or-later
 * ADB TLS/AUTH transport; protocol reviewed against Shizuku-Next (Apache-2.0).
 */
package de.mm20.launcher2.appmanagement.shizuku

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal object TelosWirelessAdb {
    private const val TAG = "TelosWirelessAdb"

    fun adbWifiEnabled(context: Context): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1
    }.getOrDefault(false)

    fun connectServiceReachable(context: Context): Boolean {
        val hosts = rememberedHosts()
        val last = TelosShizukuHost.lastPort(context)
        if (last in 1..65535 && hosts.any { tcpOpen(it, last) }) return true
        return classicTcpPorts().any { port -> hosts.any { tcpOpen(it, port) } }
    }

    suspend fun start(
        context: Context,
        prepare: String,
        launch: String,
        allowEnableWireless: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 30) return@withContext Result.failure(
            IllegalStateException("Wireless pairing requires Android 11; use computer ADB or root"),
        )
        if (allowEnableWireless) enableWirelessDebuggingBestEffort(context)
        if (!connectServiceReachable(context) && !adbWifiEnabled(context)) {
            delay(400)
        }
        if (!connectServiceReachable(context) && !adbWifiEnabled(context)) {
            return@withContext Result.failure(
                IllegalStateException("Wireless debugging is off; enable it in Developer options"),
            )
        }
        val key = TelosAdbKey(context)
        val failedEndpoints = linkedSetOf<Pair<String, Int>>()
        val errors = StringBuilder()
        val hosts = rememberedHosts()
        val last = TelosShizukuHost.lastPort(context)

        fun runOn(host: String, port: Int): Result<String>? {
            val endpoint = host to port
            if (port !in 1..65535 || endpoint in failedEndpoints || !tcpOpen(host, port)) return null
            var connected = false
            return runCatching {
                Connection(host, port, key).use { client ->
                    client.connect()
                    connected = true
                    val output = client.shell(detachedShizukuStarter(prepare, launch))
                    check(output.lineSequence().any { it == SHIZUKU_STARTER_LAUNCHED }) {
                        output.trim().ifBlank { "Wireless ADB did not launch the Shizuku starter" }
                    }
                    TelosShizukuHost.saveLastPort(context, port)
                    output.lineSequence().filter { it != SHIZUKU_STARTER_LAUNCHED }.joinToString("\n")
                }
            }.fold(
                onSuccess = { Result.success(it) },
                onFailure = { error ->
                    val mapped = if (connected) error else mapConnectError(error)
                    Log.w(TAG, "ADB $host:$port failed: ${mapped.message}")
                    // Avoid dispatching another starter if the first shell command already ran.
                    if (connected) return@fold Result.failure(mapped)
                    failedEndpoints += endpoint
                    errors.appendLine("${host}:${port}: ${mapped.message}")
                    null
                },
            )
        }

        if (last in 1..65535) {
            for (host in hosts) {
                val ok = runOn(host, last)
                if (ok != null) return@withContext ok
            }
        }
        for (port in classicTcpPorts()) {
            for (host in hosts) {
                val ok = runOn(host, port)
                if (ok != null) return@withContext ok
            }
        }

        repeat(3) { round ->
            val endpoint = discoverMdns(context, failedEndpoints) ?: return@repeat
            val ok = runOn(endpoint.first, endpoint.second)
            if (ok != null) return@withContext ok
            delay(400L * (round + 1))
        }

        val lastError = errors.toString().trim()
        Result.failure(
            IllegalStateException(
                lastError.ifBlank {
                    "Wireless ADB connection service not found; enable Wireless debugging, pair once, then Start server"
                },
            ),
        )
    }

    /**
     * Existing paired wireless ADB is a fallback only before any Shizuku command
     * was attempted. Return true once a write might have been dispatched, even
     * if the Wi-Fi socket closes; caller verifies local Settings and binder.
     */
    suspend fun disableWirelessDebugging(
        context: Context,
        guard: suspend () -> Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 30 || !guard()) return@withContext false
        val last = TelosShizukuHost.lastPort(context)
        val hosts = rememberedHosts()
        val key = TelosAdbKey(context)

        suspend fun attempt(host: String, port: Int): Boolean? {
            // Never change a different device discovered on the local network.
            if (host !in rememberedHosts() || !tcpOpen(host, port)) return null
            var dispatched = false
            return try {
                Connection(host, port, key).use { client ->
                    client.connect()
                    if (!guard()) return false
                    dispatched = true
                    client.shell(WirelessShutdownPolicy.GUARDED_COMMAND)
                }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed shell reply may mean the Wi-Fi setting was changed.
                // Don't try another endpoint once the command may have run.
                if (dispatched) true else null
            }
        }

        if (last in 1..65535) {
            for (host in hosts) {
                val attempted = attempt(host, last)
                if (attempted != null) return@withContext attempted
            }
        }
        if (!guard()) return@withContext false
        val endpoint = discoverMdns(context, emptySet()) ?: return@withContext false
        attempt(endpoint.first, endpoint.second) ?: false
    }

    private fun enableWirelessDebuggingBestEffort(context: Context) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "adb_wifi_enabled", 1)
        }
    }

    private fun classicTcpPorts(): List<Int> {
        val named = runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, "service.adb.tcp.port", "") as? String)?.toIntOrNull()
        }.getOrNull()
        return listOfNotNull(named?.takeIf { it in 1..65535 }, 5555).distinct()
    }

    private fun mapConnectError(error: Throwable): Throwable {
        val text = generateSequence(error) { it.cause }.joinToString(" ") { it.message.orEmpty() }
        if (
            text.contains("CERTIFICATE_UNKNOWN", ignoreCase = true) ||
            text.contains("SSLV3_ALERT", ignoreCase = true) ||
            text.contains("authentication failed", ignoreCase = true)
        ) {
            return IllegalStateException(
                "Wireless ADB key is not trusted on this network. Pair once more, then Start server. Pairing is not needed on every Wi-Fi join.",
                error,
            )
        }
        return if (error is IllegalStateException) error else IllegalStateException(error.message ?: error.javaClass.simpleName, error)
    }

    @RequiresApi(30)
    private suspend fun discoverMdns(context: Context, exclude: Set<Pair<String, Int>>): Pair<String, Int>? {
        return withTimeoutOrNull(15_000L) {
            suspendCancellableCoroutine { cont ->
                lateinit var discovery: TelosAdbPairingDiscovery
                discovery = TelosAdbPairingDiscovery(context, "_adb-tls-connect._tcp") { host, port ->
                    if ((host to port) in exclude) return@TelosAdbPairingDiscovery
                    if (cont.isActive) {
                        discovery.stop()
                        cont.resume(host to port)
                    }
                }
                cont.invokeOnCancellation { discovery.stop() }
                discovery.start()
            }
        }
    }

    private fun rememberedHosts(): List<String> {
        val hosts = linkedSetOf("127.0.0.1")
        runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().forEach { nic ->
                nic.inetAddresses.toList().forEach { address ->
                    if (address is java.net.Inet4Address && (address.isSiteLocalAddress || address.isLoopbackAddress)) {
                        address.hostAddress?.let { hosts += it }
                    }
                }
            }
        }
        return hosts.toList()
    }

    private fun tcpOpen(host: String, port: Int): Boolean = runCatching {
        java.net.Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress(host, port), 400)
            true
        }
    }.getOrDefault(false)

    /** TLS or classic AUTH; certificate is the same persisted identity used for SPAKE2 pairing. */
    @RequiresApi(30)
    private class Connection(private val host: String, private val port: Int, private val key: TelosAdbKey) : Closeable {
        private val socket = Socket()
        private var tls: SSLSocket? = null
        private lateinit var input: DataInputStream
        private lateinit var output: DataOutputStream
        private data class Packet(val command: Int, val arg0: Int, val arg1: Int, val bytes: ByteArray)

        fun connect() {
            socket.connect(InetSocketAddress(host, port), 5_000)
            socket.soTimeout = 15_000
            socket.tcpNoDelay = true
            input = DataInputStream(socket.getInputStream())
            output = DataOutputStream(socket.getOutputStream())
            write(CNXN, 0x01000000, 4096, "host::\u0000".toByteArray())
            var message = read()
            if (message.command == STLS) {
                write(STLS, 0x01000000, 0)
                val secured = (key.sslContext.socketFactory.createSocket(socket, host, port, true) as SSLSocket)
                tls = secured
                secured.soTimeout = 15_000
                try {
                    secured.startHandshake()
                } catch (error: SSLException) {
                    throw error
                }
                input = DataInputStream(secured.inputStream)
                output = DataOutputStream(secured.outputStream)
                message = read()
            }
            if (message.command == AUTH) {
                check(message.arg0 == AUTH_TOKEN) { "Wireless ADB authentication failed" }
                write(AUTH, AUTH_SIGNATURE, 0, key.sign(message.bytes))
                message = read()
                if (message.command != CNXN) {
                    write(AUTH, AUTH_RSAPUBLICKEY, 0, key.adbPublicKey)
                    message = read()
                }
            }
            check(message.command == CNXN) { "Wireless ADB authentication failed" }
        }

        fun shell(command: String): String {
            write(OPEN, 1, 0, "shell:$command\u0000".toByteArray())
            val first = read()
            when (first.command) {
                CLSE -> {
                    write(CLSE, 1, first.arg0)
                    error("ADB rejected the starter command")
                }
                OKAY -> Unit
                else -> error("ADB rejected the starter command")
            }
            val result = java.io.ByteArrayOutputStream()
            while (true) {
                val message = read()
                when (message.command) {
                    WRTE -> {
                        val count = minOf(message.bytes.size, 64 * 1024 - result.size())
                        if (count > 0) result.write(message.bytes, 0, count)
                        write(OKAY, 1, message.arg0)
                    }
                    CLSE -> {
                        write(CLSE, 1, message.arg0)
                        return result.toString("UTF-8")
                    }
                    else -> error("Unexpected ADB response")
                }
            }
        }

        private fun write(command: Int, arg0: Int, arg1: Int, bytes: ByteArray = byteArrayOf()) {
            val checksum = bytes.sumOf { it.toInt() and 255 }
            output.write(ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(command).putInt(arg0).putInt(arg1).putInt(bytes.size)
                .putInt(checksum).putInt(command.inv()).array())
            output.write(bytes)
            output.flush()
        }

        private fun read(): Packet {
            val header = ByteArray(24).also { input.readFully(it) }
            val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val command = buffer.int
            val arg0 = buffer.int
            val arg1 = buffer.int
            val size = buffer.int
            val checksum = buffer.int
            check(buffer.int == command.inv() && size in 0..(1024 * 1024)) { "Invalid ADB header" }
            val bytes = ByteArray(size).also { input.readFully(it) }
            check(bytes.sumOf { it.toInt() and 255 } == checksum) { "Invalid ADB checksum" }
            return Packet(command, arg0, arg1, bytes)
        }

        override fun close() {
            runCatching { tls?.close() }
            runCatching { socket.close() }
        }
    }

    private const val CNXN = 0x4e584e43
    private const val STLS = 0x534c5453
    private const val OPEN = 0x4e45504f
    private const val OKAY = 0x59414b4f
    private const val WRTE = 0x45545257
    private const val CLSE = 0x45534c43
    private const val AUTH = 0x48545541
    private const val AUTH_TOKEN = 1
    private const val AUTH_SIGNATURE = 2
    private const val AUTH_RSAPUBLICKEY = 3
}
