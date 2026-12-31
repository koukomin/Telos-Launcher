package de.mm20.launcher2.ui.downloads

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.ui.settings.resolveSettingsStartRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadLinksIntentTest {
    @Test
    fun sharingTheSameLinksAgainReplacesTheRouteInTheSameTask() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val urls = listOf("https://example.test/first.zip", "https://example.test/second.zip")
        val first = downloadLinksIntent(context, urls)
        val second = downloadLinksIntent(context, urls)
        val firstRoute = resolveSettingsStartRoute(first) as DownloadsRoute
        val secondRoute = resolveSettingsStartRoute(second) as DownloadsRoute

        assertTrue(first.filterEquals(second))
        assertEquals("de.mm20.launcher2.ui.settings.TelosApp_downloads", first.component?.className)
        assertEquals("telos-task://app/downloads", first.dataString)
        assertEquals(urls, firstRoute.initialUrls)
        assertEquals(urls, secondRoute.initialUrls)
        assertNotEquals(firstRoute, secondRoute)
    }

    @Test
    fun legacyLinkWithoutRequestStillOpensTheAddRoute() {
        val urls = arrayListOf("https://example.test/file.zip")
        val legacy = Intent()
            .putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_DOWNLOADS)
            .putStringArrayListExtra(SettingsDeepLinkContract.EXTRA_DOWNLOAD_URLS, urls)
        assertEquals(DownloadsRoute(initialUrls = urls), resolveSettingsStartRoute(legacy))
    }
}
