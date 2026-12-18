package de.mm20.launcher2.webappshortcuts

import android.webkit.URLUtil
import de.mm20.launcher2.search.SearchableRepository
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.search.WebReader
import de.mm20.launcher2.searchable.SavableSearchableRepository
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.IOException
import java.io.UncheckedIOException
import java.net.MalformedURLException
import java.net.URISyntaxException
import java.net.URL
import java.util.UUID

interface WebAppShortcutRepository : SearchableRepository<WebAppShortcut> {
    /**
     * Best-effort favicon/manifest icon lookup for [url], used to pre-fill a suggested icon
     * when the user creates a new web app shortcut. Returns null if none could be found or on
     * any network/parsing error.
     */
    suspend fun findFavicon(url: String): String?

    fun create(
        label: String,
        url: String,
        iconUri: String?,
        faviconUrl: String?,
        rendererPackage: String? = null,
        showInGrid: Boolean = true,
        showInPanel: Boolean = false,
        order: Int = 0,
        iconSource: WebAppShortcut.IconSource = WebAppShortcut.IconSource.Website,
        customCss: String? = null,
        notificationsEnabled: Boolean = false,
        adBlockMode: WebAppShortcut.AdBlockMode? = null,
        cookieOptions: WebAppShortcut.CookieOptions? = null,
    ): WebAppShortcut

    fun update(
        shortcut: WebAppShortcut,
        label: String,
        url: String,
        iconUri: String?,
        faviconUrl: String?,
        rendererPackage: String? = null,
        showInGrid: Boolean = true,
        showInPanel: Boolean = false,
        order: Int = 0,
        iconSource: WebAppShortcut.IconSource = WebAppShortcut.IconSource.Website,
        customCss: String? = null,
        notificationsEnabled: Boolean = false,
        adBlockMode: WebAppShortcut.AdBlockMode? = null,
        cookieOptions: WebAppShortcut.CookieOptions? = null,
    ): WebAppShortcut

    fun delete(shortcut: WebAppShortcut)
}

internal class WebAppShortcutRepositoryImpl(
    private val savableSearchableRepository: SavableSearchableRepository,
) : WebAppShortcutRepository {

    private val httpClient by lazy {
        HttpClient {
            install(HttpTimeout) {
                // 200 ms for connecting (and 1 s per read incl. the TLS handshake) failed on most mobile connections
                connectTimeoutMillis = 2000
                requestTimeoutMillis = 6000
                socketTimeoutMillis = 3000
            }
        }
    }

    override fun search(query: String, allowNetwork: Boolean): Flow<List<WebAppShortcut>> {
        return savableSearchableRepository.get(includeTypes = listOf(WebAppShortcutImpl.Domain))
            .map { items ->
                items.filterIsInstance<WebAppShortcut>()
                    .filter { query.isBlank() || de.mm20.launcher2.search.GreekFold.contains(it.label, query) }
            }
    }

    override fun create(
        label: String,
        url: String,
        iconUri: String?,
        faviconUrl: String?,
        rendererPackage: String?,
        showInGrid: Boolean,
        showInPanel: Boolean,
        order: Int,
        iconSource: WebAppShortcut.IconSource,
        customCss: String?,
        notificationsEnabled: Boolean,
        adBlockMode: WebAppShortcut.AdBlockMode?,
        cookieOptions: WebAppShortcut.CookieOptions?,
    ): WebAppShortcut {
        val shortcut = WebAppShortcutImpl(
            id = UUID.randomUUID().toString(),
            label = label,
            url = normalizeWebUrl(url),
            iconUri = iconUri,
            faviconUrl = faviconUrl.takeUnless { WebReader.reserved(rendererPackage) },
            color = null,
            rendererPackage = rendererPackage,
            customCss = customCss,
            showInGrid = showInGrid,
            showInPanel = showInPanel,
            order = order,
            iconSource = iconSource,
            notificationsEnabled = notificationsEnabled && !WebReader.reserved(rendererPackage),
            adBlockMode = adBlockMode ?: WebAppShortcut.AdBlockMode.Global,
            cookieOptions = cookieOptions ?: WebAppShortcut.CookieOptions(),
        )
        savableSearchableRepository.insert(shortcut)
        return shortcut
    }

    override fun update(
        shortcut: WebAppShortcut,
        label: String,
        url: String,
        iconUri: String?,
        faviconUrl: String?,
        rendererPackage: String?,
        showInGrid: Boolean,
        showInPanel: Boolean,
        order: Int,
        iconSource: WebAppShortcut.IconSource,
        customCss: String?,
        notificationsEnabled: Boolean,
        adBlockMode: WebAppShortcut.AdBlockMode?,
        cookieOptions: WebAppShortcut.CookieOptions?,
    ): WebAppShortcut {
        shortcut as WebAppShortcutImpl
        val updated = shortcut.copy(
            label = label,
            url = normalizeWebUrl(url),
            iconUri = iconUri,
            faviconUrl = faviconUrl.takeUnless { WebReader.reserved(rendererPackage) },
            rendererPackage = rendererPackage,
            customCss = customCss,
            showInGrid = showInGrid,
            showInPanel = showInPanel,
            order = order,
            iconSource = iconSource,
            notificationsEnabled = notificationsEnabled && !WebReader.reserved(rendererPackage),
            adBlockMode = adBlockMode ?: shortcut.adBlockMode,
            cookieOptions = cookieOptions ?: shortcut.cookieOptions,
        )
        savableSearchableRepository.update(updated)
        return updated
    }

    override fun delete(shortcut: WebAppShortcut) {
        savableSearchableRepository.delete(shortcut)
    }

    override suspend fun findFavicon(url: String): String? {
        return withContext(Dispatchers.IO) {
            val normalizedUrl = normalizeWebUrl(url)
            if (!URLUtil.isValidUrl(normalizedUrl)) return@withContext null
            try {
                val response = httpClient.get {
                    url(normalizedUrl)
                }
                val body = response.bodyAsText()
                val doc = Jsoup.parse(body)
                var favicon = doc.select("link[rel=apple-touch-icon]").attr("href")
                if (favicon.isBlank()) favicon =
                    doc.head().select("meta[itemprop=image]").attr("content")
                if (favicon.isBlank()) favicon = doc.select("link[rel=icon]").attr("href")
                if (favicon.isBlank()) favicon =
                    doc.head().select("link[href~=.*\\.(ico|png)]").attr("href")
                if (favicon.isNotBlank()) favicon = resolveUrl(response.request.url, favicon)
                favicon.takeIf { it.isNotBlank() }
            } catch (e: IOException) {
                null
            } catch (e: UncheckedIOException) {
                null
            } catch (e: URISyntaxException) {
                null
            } catch (e: RuntimeException) {
                null
            }
        }
    }

    private fun resolveUrl(url: Url, link: String): String {
        return try {
            URL(URL(url.toString()), link).toString()
        } catch (e: MalformedURLException) {
            ""
        }
    }
}

/** Adds https:// when the scheme is missing. The scheme check ignores case ("HTTPS://x" is a complete address). */
internal fun normalizeWebUrl(url: String): String {
    val u = url.trim()
    return if (u.startsWith("https://", ignoreCase = true) || u.startsWith("http://", ignoreCase = true)) u else "https://$u"
}
