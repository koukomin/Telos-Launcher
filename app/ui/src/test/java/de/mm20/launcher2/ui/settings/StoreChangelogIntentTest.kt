package de.mm20.launcher2.ui.settings

import android.content.Intent
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.ui.store.StoreDashboardRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class StoreChangelogIntentTest {
    @Test fun storeLinksStayUnchangedUnlessChangelogIsRequested() {
        val intent = Intent().putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_STORE)
        assertEquals(StoreDashboardRoute(), resolveSettingsStartRoute(intent))
        intent.putExtra(SettingsDeepLinkContract.EXTRA_STORE_TELOS_CHANGELOG, true)
        val first = resolveSettingsStartRoute(intent) as StoreDashboardRoute
        val second = resolveSettingsStartRoute(intent) as StoreDashboardRoute
        assertTrue(first.openTelosChangelog)
        assertNotEquals(first.changelogRequestId, second.changelogRequestId)
    }
}
