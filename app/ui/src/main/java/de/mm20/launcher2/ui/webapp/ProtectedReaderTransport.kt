package de.mm20.launcher2.ui.webapp

import de.mm20.launcher2.network.api.LocalProxyState
import de.mm20.launcher2.network.tor.TorSocksSession
import de.mm20.launcher2.search.WebReader
import de.mm20.launcher2.webappshortcuts.parseWebReaderDocument
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class ReaderRoute(val proxy: Proxy, val sessionId: Long, val configId: Int? = null)

/** No direct mode: the proxy and its lifetime always come from the selected connection. */
internal fun readerRoute(reader: WebReader?, tor: TorSocksSession?, wg: LocalProxyState): ReaderRoute? {
    return when (reader) {
        WebReader.Tor -> tor?.takeIf { it.port in 1..65535 }?.let {
            ReaderRoute(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", it.port)), it.sessionId)
        }
        WebReader.WireGuard -> (wg as? LocalProxyState.Ready)?.takeIf {
            it.endpoint.host == "127.0.0.1" && it.endpoint.port in 1..65535
        }?.let {
            ReaderRoute(Proxy(Proxy.Type.HTTP, InetSocketAddress(it.endpoint.host, it.endpoint.port)), it.sessionId, it.configId)
        }
        null -> null
    }
}

internal fun readerCall(url: String, proxy: Proxy): Call {
    require(
        proxy.type() in setOf(Proxy.Type.SOCKS, Proxy.Type.HTTP) &&
            (proxy.address() as? InetSocketAddress)?.hostString == "127.0.0.1"
    )
    val target = url.toHttpUrl()
    require(target.isReaderHttps())
    val client = OkHttpClient.Builder().proxy(proxy)
        // No idle tunnels survive a completed navigation or a route switch.
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .dns(object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> =
                if (hostname == "127.0.0.1") listOf(java.net.InetAddress.getByName(hostname))
                else throw java.net.UnknownHostException()
        })
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .addInterceptor { chain -> followReaderRedirects(chain.request(), chain::proceed) }
        .callTimeout(30, TimeUnit.SECONDS).build()
    return client.newCall(Request.Builder().url(target).build())
}

private const val MAX_READER_REDIRECTS = 5

// Keep all hops in a single Call so disconnects can cancel the entire navigation.
internal fun followReaderRedirects(initial: Request, exchange: (Request) -> Response): Response {
    var request = initial
    val visited = mutableSetOf(initial.url.newBuilder().fragment(null).build())
    repeat(MAX_READER_REDIRECTS) {
        val response = exchange(request)
        val next = response.header("Location")
            ?.takeIf { response.code in setOf(301, 302, 303, 307, 308) }
            ?.let { readerLink(request.url, it) }
        if (next == null || !visited.add(next)) return response
        response.close()
        request = request.newBuilder().url(next).build()
    }
    return exchange(request)
}

internal data class ReaderPage(val text: String, val links: List<ReaderLink>)

internal data class ReaderLink(val url: HttpUrl, val label: String)

/** Resolves links against the actual HTTPS response URL. The document cannot set its own base URL. */
internal fun readerLink(page: HttpUrl, href: String): HttpUrl? {
    if (href.isBlank() || href.trimStart().startsWith('#') || href.length > 8_192) return null
    val target = page.resolve(href)?.newBuilder()?.fragment(null)?.build() ?: return null
    return target.takeIf {
        it.isReaderHttps() && it.host == page.host && it.port == page.port &&
            it != page.newBuilder().fragment(null).build()
    }
}

private fun HttpUrl.isReaderHttps(): Boolean = isHttps && username.isEmpty() && password.isEmpty()

internal fun Call.readPage(): ReaderPage? = try {
    execute().use { response ->
        val body = response.body
        val type = body.contentType()
        val page = response.request.url
        if (!response.isSuccessful || type?.type != "text" || body.source().request(1_048_577L)) {
            return@use null
        }
        val raw = body.string()
        when (type.subtype) {
            "plain" -> ReaderPage(raw.take(100_000), emptyList())
            "html" -> {
                val doc = parseWebReaderDocument(raw)
                val links = doc.links.mapNotNull { link ->
                    readerLink(page, link.href)?.let { ReaderLink(it, link.title.ifBlank { it.encodedPath }) }
                }.distinctBy { it.url }.take(100)
                ReaderPage(doc.text, links)
            }
            else -> ReaderPage(parseWebReaderDocument(raw).text, emptyList())
        }.takeUnless { it.text.isBlank() && it.links.isEmpty() }
    }
} catch (_: IOException) {
    null
}
