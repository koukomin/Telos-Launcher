package de.mm20.launcher2.comms.stremio

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioCatalogResultTest {
    private val addon = Addon("https://127.0.0.1", AddonManifest("test", "test"))
    private val catalog = AddonCatalog("movie", "test", "test")

    @Test fun providerFailureIsReportedWithoutChangingLegacyBehavior() = runBlocking {
        val client = StremioClient()
        assertTrue(client.catalogResult(addon, catalog).isFailure)
        assertTrue(client.catalog(addon, catalog).isEmpty())
    }

    @Test fun cancelledRequestIsNotReportedAsProviderFailure() = runBlocking {
        val cancelled = Job().apply { cancel() }
        var wasCancelled = false
        try {
            withContext(cancelled) { StremioClient().catalogResult(addon, catalog) }
        } catch (_: CancellationException) {
            wasCancelled = true
        }
        assertTrue(wasCancelled)
    }
}
