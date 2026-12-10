package de.mm20.launcher2.appmanagement.shizuku

import android.util.Log
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Compatibility bridge for apps on this device.
 * INVARIANT: Start only after explicit user confirmation. Never listen on a network interface.
 */
object TelosLocalAdbProxy {
    private const val TAG = "TelosLocalAdbProxy"
    const val DEFAULT_PORT = 15555

    private val lock = Any()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()
    private var listener: ServerSocket? = null
    private var job: Job? = null
    private val clients = mutableSetOf<Socket>()

    suspend fun start(): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (listener != null) return@synchronized true
            val server = ServerSocket()
            try {
                server.bind(InetSocketAddress("127.0.0.1", DEFAULT_PORT))
            } catch (e: Exception) {
                runCatching { server.close() }
                Log.w(TAG, "Could not start Local ADB Proxy", e)
                return@synchronized false
            }
            listener = server
            _running.value = true
            job = scope.launch {
                try {
                    while (true) {
                        val client = server.accept()
                        val accepted = synchronized(lock) {
                            listener === server && clients.add(client)
                        }
                        if (!accepted) {
                            client.close()
                            break
                        }
                        launch {
                            try {
                                handleClient(client)
                            } finally {
                                synchronized(lock) { clients.remove(client) }
                            }
                        }
                    }
                } catch (e: IOException) {
                    synchronized(lock) {
                        if (listener === server) Log.w(TAG, "Local ADB Proxy stopped", e)
                    }
                } finally {
                    synchronized(lock) {
                        if (listener === server) stop()
                    }
                }
            }
            true
        }
    }

    fun stop() = synchronized(lock) {
        runCatching { listener?.close() }
        listener = null
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        job?.cancel()
        job = null
        _running.value = false
    }

    private suspend fun handleClient(socket: Socket) {
        try {
            socket.use { client ->
                val buffer = ByteArray(4096)
                val read = client.getInputStream().read(buffer)
                if (read <= 0) return
                currentCoroutineContext().ensureActive()
                val command = String(buffer, 0, read, Charsets.UTF_8)
                val result = TelosShellEngine.execResult(command, timeoutMs = 15_000L)
                client.getOutputStream().apply {
                    write(result.stdout.toByteArray(Charsets.UTF_8))
                    flush()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            synchronized(lock) {
                if (socket in clients) Log.w(TAG, "Local ADB Proxy client disconnected", e)
            }
        }
    }
}
