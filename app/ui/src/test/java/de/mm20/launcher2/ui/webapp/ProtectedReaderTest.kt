package de.mm20.launcher2.ui.webapp

import de.mm20.launcher2.network.api.LocalProxyEndpoint
import de.mm20.launcher2.network.api.LocalProxyState
import de.mm20.launcher2.network.tor.TorSocksSession
import de.mm20.launcher2.search.WebReader
import de.mm20.launcher2.webappshortcuts.parseWebReaderDocument
import de.mm20.launcher2.webappshortcuts.webAppIconData
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URI
import kotlin.concurrent.thread
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class ProtectedReaderTest {
    private val cleartextExampleUrl = URI("http", "example.invalid", null, null).toString()

    @Test fun absentRoutesNeverUseTheOtherProxyOrDirectMode() {
        val wg = LocalProxyState.Ready(1, LocalProxyEndpoint("127.0.0.1", 8080))
        assertNull(readerRoute(WebReader.Tor, null, wg))
        assertNull(readerRoute(WebReader.Tor, TorSocksSession(0, 1), wg))
        assertNull(readerRoute(WebReader.WireGuard, TorSocksSession(9050, 1), LocalProxyState.Off))
        assertNull(readerRoute(WebReader.from("telos-reader:unknown"), TorSocksSession(9050, 1), wg))
        val target = "https://example.invalid".toHttpUrl()
        assertThrows(IllegalArgumentException::class.java) { readerCall(target.toString(), Proxy.NO_PROXY) }
        val proxy = requireNotNull(readerRoute(WebReader.WireGuard, null, wg)).proxy
        assertEquals(target, readerCall(target.toString(), proxy).request().url)
        assertThrows(IllegalArgumentException::class.java) { readerCall(cleartextExampleUrl, proxy) }
    }

    @Test fun connectSendsTheUnresolvedHostnameToTheWireguardProxy() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val wg = LocalProxyState.Ready(1, LocalProxyEndpoint("127.0.0.1", server.localPort))
            val proxy = requireNotNull(readerRoute(WebReader.WireGuard, null, wg)).proxy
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

    @Test fun torSendsAnUnresolvedHostnameThroughSocks() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val proxy = requireNotNull(readerRoute(WebReader.Tor, TorSocksSession(server.localPort, 1), LocalProxyState.Off)).proxy
            val call = readerCall("https://fixture.invalid:8443", proxy)
            val worker = thread { runCatching { call.execute().close() } }
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val input = DataInputStream(socket.getInputStream())
                    assertEquals(5, input.readUnsignedByte())
                    assertTrue(0.toByte() in input.readNBytes(input.readUnsignedByte()))
                    socket.getOutputStream().write(byteArrayOf(5, 0))
                    assertArrayEquals(byteArrayOf(5, 1, 0, 3), input.readNBytes(4))
                    assertEquals("fixture.invalid", input.readNBytes(input.readUnsignedByte()).decodeToString())
                    assertEquals(8443, input.readUnsignedShort())
                }
            } finally {
                call.cancel()
                worker.join(5000)
            }
        }
    }

    @Test fun reconnectingOnTheSamePortStartsANewReaderLifetime() {
        val tor = TorSocksSession(9050, 1)
        val wireguard = LocalProxyState.Ready(1, LocalProxyEndpoint("127.0.0.1", 8080), 1)
        val modes = listOf(WebReader.Tor, WebReader.WireGuard)
        for (mode in modes) {
            val previous = requireNotNull(readerRoute(mode, tor, wireguard))
            val reconnected = requireNotNull(readerRoute(mode, tor.copy(sessionId = 2), wireguard.copy(sessionId = 2)))
            assertEquals(previous.proxy, reconnected.proxy)
            assertNotEquals(previous, reconnected)
        }
        assertEquals(readerRoute(WebReader.Tor, tor, wireguard), readerRoute(WebReader.Tor, tor, LocalProxyState.Off))
        assertEquals(readerRoute(WebReader.WireGuard, tor, wireguard), readerRoute(WebReader.WireGuard, null, wireguard))
    }

    @Test fun readerDoesNotAcceptExternalProxyEndpoints() {
        val endpoint = LocalProxyEndpoint("192.0.2.10", 8080)
        assertNull(readerRoute(WebReader.WireGuard, null, LocalProxyState.Ready(1, endpoint)))
        val external = Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(endpoint.host, endpoint.port))
        assertThrows(IllegalArgumentException::class.java) { readerCall("https://fixture.invalid", external) }
    }

    @Test fun onlyVisibleSameOriginHttpsDocumentLinksAreNavigable() {
        val page = "https://fixture.invalid/section/page".toHttpUrl()
        val cleartext = page.newBuilder().scheme("http").encodedPath("/next").build()
        val document = parseWebReaderDocument(
            """<base href="https://external.invalid/">
            <p>Visible text</p>
            <a href="../next#heading">Next</a>
            <a href="./named" aria-label="Named"><img src="https://external.invalid/image"></a>
            <a href="https://external.invalid/next">External</a>
            <a href="${cleartext}">Insecure</a>
            <a href="//fixture.invalid:8443/next">Different port</a>
            <a href="https://user@fixture.invalid/next">Credentials</a>
            <a href="javascript:void(0)">Script link</a>
            <a href="mailto:someone@fixture.invalid">Mail</a>
            <a href="#heading">Fragment</a>
            <a download href="/export">Download</a>
            <form><a href="/form">Form link</a></form>
            <script>Secret script</script>""".trimIndent()
        )
        val links = document.links.mapNotNull { link -> readerLink(page, link.href)?.let { link.title to it.toString() } }
        assertEquals(
            listOf("Next" to "https://fixture.invalid/next", "Named" to "https://fixture.invalid/section/named"),
            links,
        )
        assertTrue("Visible text" in document.text)
        assertFalse("Secret script" in document.text)
        assertFalse("Form link" in document.text)
    }

    @Test fun redirectsStopBeforeRequestingADifferentOrigin() {
        for (external in listOf("//other.invalid/page", "//fixture.invalid:8443/page", cleartextExampleUrl)) {
            val requested = mutableListOf<String>()
            followReaderRedirects(readerRequest()) { request ->
                requested += request.url.encodedPath
                redirect(request, if (requested.size == 1) "/canonical" else external)
            }.use { assertEquals(302, it.code) }
            assertEquals(listOf("/initial", "/canonical"), requested)
        }
    }

    @Test fun redirectLoopsDoNotSendDuplicateRequests() {
        val requested = mutableListOf<String>()
        followReaderRedirects(readerRequest()) { request ->
            requested += request.url.encodedPath
            redirect(request, if (requested.size == 1) "/canonical" else "/initial#top")
        }.use { assertEquals(302, it.code) }
        assertEquals(listOf("/initial", "/canonical"), requested)
    }

    @Test fun distinctRedirectChainHasABoundedNumberOfRequests() {
        var requests = 0
        followReaderRedirects(readerRequest()) { request ->
            requests++
            redirect(request, "/hop-$requests")
        }.use { assertEquals(302, it.code) }
        assertEquals(6, requests)
    }

    private fun readerRequest() = Request.Builder().url("https://fixture.invalid/initial").build()

    private fun redirect(request: Request, destination: String) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(302).message("Found")
        .header("Location", destination).body("".toResponseBody()).build()

    @Test fun protectedIconsDoNotLoadPersistedNetworkImages() {
        val remote = "https://fixture.invalid/icon.png"
        assertNull(webAppIconData(WebReader.Tor.id, null, remote))
        assertNull(webAppIconData(WebReader.WireGuard.id, remote, null))
        assertNull(webAppIconData("telos-reader:unknown", remote, remote))
        assertEquals("/private/icon.png", webAppIconData(WebReader.Tor.id, "/private/icon.png", remote))
        assertEquals(remote, webAppIconData(null, null, remote))
    }
}
