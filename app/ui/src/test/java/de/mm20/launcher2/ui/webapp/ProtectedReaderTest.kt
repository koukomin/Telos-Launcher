package de.mm20.launcher2.ui.webapp

import de.mm20.launcher2.network.api.LocalProxyEndpoint
import de.mm20.launcher2.network.api.LocalProxyState
import de.mm20.launcher2.search.WebReader
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URI
import kotlin.concurrent.thread
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class ProtectedReaderTest {
    private val cleartextExampleUrl = URI("http", "example.invalid", null, null).toString()

    @Test fun absentRoutesNeverUseTheOtherProxyOrDirectMode() {
        val wg = LocalProxyState.Ready(1, LocalProxyEndpoint("127.0.0.1", 8080))
        assertNull(readerProxy(WebReader.Tor, false, 9050, wg))
        assertNull(readerProxy(WebReader.Tor, true, 0, wg))
        assertNull(readerProxy(WebReader.WireGuard, true, 9050, LocalProxyState.Off))
        assertNull(readerProxy(WebReader.from("telos-reader:unknown"), true, 9050, wg))
        val target = "https://example.invalid".toHttpUrl()
        assertThrows(IllegalArgumentException::class.java) { readerCall(target.toString(), Proxy.NO_PROXY) }
        val proxy = requireNotNull(readerProxy(WebReader.WireGuard, false, 0, wg))
        assertEquals(target, readerCall(target.toString(), proxy).request().url)
        assertThrows(IllegalArgumentException::class.java) { readerCall(cleartextExampleUrl, proxy) }
    }

    @Test fun connectSendsTheUnresolvedHostnameToTheWireguardProxy() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val wg = LocalProxyState.Ready(1, LocalProxyEndpoint("127.0.0.1", server.localPort))
            val proxy = requireNotNull(readerProxy(WebReader.WireGuard, false, 0, wg))
            val call = readerCall("https://fixture.invalid", proxy)
            val worker = thread { runCatching { call.execute().close() } }
            try {
                server.accept().use {
                    it.soTimeout = 5000
                    assertEquals("CONNECT fixture.invalid:443 HTTP/1.1", it.getInputStream().bufferedReader().readLine())
                }
            } finally {
                call.cancel()
                worker.join(5000)
            }
        }
    }
}
