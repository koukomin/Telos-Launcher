package de.mm20.launcher2.data.store.fetcher

import de.mm20.launcher2.store.model.AppSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FDroidFetcherTransportTest {
    @Test fun crossOriginAndHttpRedirectsCannotBeFollowed() = runBlocking {
        for (redirect in listOf("https://other.example/repo/entry.jar", java.net.URI("http", "f-droid.org", "/repo/entry.jar", null).toASCIIString())) {
            val requests = mutableListOf<String>()
            HttpClient(MockEngine { request ->
                requests += request.url.toString()
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, redirect))
            }).use { client ->
                val fetcher = FDroidFetcher(client, { listOf("arm64-v8a") }, { 34 })
                assertNull(fetcher.fetchLatestRelease(AppSource.FDroid("org.fdroid.fdroid")))
                assertEquals(listOf("https://f-droid.org/repo/entry.jar"), requests)
            }
        }
    }

    @Test fun unpinnedCustomRepoIsRejectedBeforeNetworkAndFingerprintIsNotSent() = runBlocking {
        val requests = mutableListOf<String>()
        HttpClient(MockEngine { request ->
            requests += request.url.toString()
            respond("", HttpStatusCode.NotFound)
        }).use { client ->
            val fetcher = FDroidFetcher(client, { listOf("arm64-v8a") }, { 34 })
            assertNull(fetcher.fetchLatestRelease(AppSource.FDroid("org.example.app", "https://repo.example/fdroid")))
            assertTrue(requests.isEmpty())
            val pin = "a".repeat(64)
            assertNull(fetcher.fetchLatestRelease(AppSource.FDroid("org.example.app", "https://repo.example/fdroid?fingerprint=$pin")))
            assertEquals(listOf("https://repo.example/fdroid/entry.jar"), requests)
        }
    }
}
