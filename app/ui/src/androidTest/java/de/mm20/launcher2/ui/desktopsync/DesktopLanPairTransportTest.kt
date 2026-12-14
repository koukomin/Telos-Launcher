package de.mm20.launcher2.ui.desktopsync

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class DesktopLanPairTransportTest {
    @Test fun savedTlsFlagSendsTlsHandshakeForBundleRequest() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "synthetic-lan-pair-${System.nanoTime()}"
        val context = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
                base.getSharedPreferences(nameForTest, mode)

            private val nameForTest = name
        }
        val prefs = base.getSharedPreferences(name, Context.MODE_PRIVATE)
        val executor = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 10_000
                val requests = executor.submit<Int> {
                    server.accept().use { socket ->
                        socket.soTimeout = 10_000
                        val reader = socket.getInputStream().bufferedReader()
                        val request = reader.readLine()
                        check(request.startsWith("POST /v1/pair "))
                        var length = 0
                        while (true) {
                            val line = reader.readLine() ?: error("Unexpected EOF")
                            if (line.isEmpty()) break
                            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                length = line.substringAfter(':').trim().toInt()
                            }
                        }
                        repeat(length) { check(reader.read() >= 0) }
                        val body = """{"token":"synthetic-token"}"""
                        socket.getOutputStream().write(
                            ("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n" + body).toByteArray()
                        )
                    }
                    server.accept().use { it.getInputStream().read() }
                }

                val paired = DesktopLanPairClient.pair(
                    context,
                    DesktopLanPairClient.PairPayload("ABCD2345", "127.0.0.1", server.localPort),
                )
                assertTrue(paired.isSuccess)
                assertFalse(prefs.getBoolean("pair_tls", true))

                // Simulate a TLS pairing against this plain listener: a handshake must be sent
                // before any HTTP Authorization header, even though it cannot complete.
                prefs.edit().putBoolean("pair_tls", true).commit()
                assertTrue(DesktopLanPairClient.fetchDesktopBundle(context).isFailure)
                assertEquals(0x16, requests.get(10, TimeUnit.SECONDS))
            }
        } finally {
            executor.shutdownNow()
            prefs.edit().clear().commit()
            base.deleteSharedPreferences(name)
        }
    }
}
