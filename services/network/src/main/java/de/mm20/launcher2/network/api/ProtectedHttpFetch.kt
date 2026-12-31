package de.mm20.launcher2.network.api

import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * HTTPS fetch that can only go through a local proxy: no direct mode, no
 * DNS resolution outside the proxy, no SSL redirects. Extracted from the
 * webapp reader UI so OkHttp stays behind :services:network (stage 3 of
 * docs/dev-notes/app-ui-split-plan.md).
 */
class ProtectedHttpFetch private constructor(private val call: Call) {

    /**
     * Executes the request and returns the response body as text.
     * Throws on non-success status, non-text content type, or a body
     * larger than [maxBytes].
     */
    fun executeText(maxBytes: Long): String = call.execute().use { response ->
        require(response.isSuccessful)
        val body = response.body
        require(body.contentType()?.type == "text")
        require(!body.source().request(maxBytes + 1))
        body.string()
    }

    fun cancel() {
        call.cancel()
    }

    companion object {
        /** Validates [url] and [proxy]; throws [IllegalArgumentException] on either. */
        fun create(url: String, proxy: Proxy): ProtectedHttpFetch {
            require(proxy.type() != Proxy.Type.DIRECT)
            val target = url.toHttpUrl()
            require(target.isHttps && target.username.isEmpty() && target.password.isEmpty())
            val client = OkHttpClient.Builder().proxy(proxy)
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        if (hostname == "127.0.0.1") listOf(InetAddress.getByName(hostname))
                        else throw UnknownHostException()
                })
                .followSslRedirects(false).retryOnConnectionFailure(false)
                .callTimeout(30, TimeUnit.SECONDS).build()
            return ProtectedHttpFetch(client.newCall(Request.Builder().url(target).build()))
        }
    }
}
