package de.mm20.launcher2.appmanagement.shizuku

import android.content.Context
import android.util.Log
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import kotlin.jvm.Volatile

/**
 * Shizuku+ Local ADB Proxy:
 * Emulates an ADB TCP server on local port `15555`. Legacy ADB-dependent applications
 * on the device connect to port 15555 without keeping system Wireless ADB enabled.
 */
object TelosLocalAdbProxy {
    private const val TAG = "TelosLocalAdbProxy"
    const val DEFAULT_PORT = 15555

    private var serverSocket: ServerSocket? = null
    private var job: Job? = null
    @Volatile var isRunning: Boolean = false

    fun start(context: Context, port: Int = DEFAULT_PORT) {
        if (isRunning) return
        job = CoroutineScope(Dispatchers.IO).launch {
            try {
                serverSocket = ServerSocket(port)
                isRunning = true
                Log.i(TAG, "Shizuku+ Local ADB Proxy listening on port $port")
                while (isRunning) {
                    val socket = serverSocket?.accept() ?: break
                    handleClient(socket)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Local ADB Proxy stopped: ${e.message}")
            } finally {
                isRunning = false
            }
        }
    }

    fun stop() {
        isRunning = false
        kotlin.runCatching { serverSocket?.close() }
        job?.cancel()
        job = null
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                socket.use { s ->
                    val input = s.getInputStream()
                    val output = s.getOutputStream()
                    val buffer = ByteArray(4096)
                    val read = input.read(buffer)
                    if (read > 0) {
                        val cmd = String(buffer, 0, read, StandardCharsets.UTF_8)
                        val result = TelosShellEngine.execResult(cmd, timeoutMs = 15_000L)
                        output.write(result.stdout.toByteArray(StandardCharsets.UTF_8))
                        output.flush()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Client socket error: ${e.message}")
            }
        }
    }
}
