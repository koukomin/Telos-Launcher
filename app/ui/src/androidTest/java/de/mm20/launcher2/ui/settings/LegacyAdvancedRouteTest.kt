package de.mm20.launcher2.ui.settings

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.search.SettingsSearchRepository
import de.mm20.launcher2.ui.system.SystemDashboardRoute
import de.mm20.launcher2.ui.settings.advanced.AdvancedSettingsRoute
import org.junit.Assert.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LegacyAdvancedRouteTest {
    @Test fun oldAdvancedLinksOpenSystem() {
        val intent = Intent().putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, "settings/advanced")
        assertEquals(SystemDashboardRoute(), resolveSettingsStartRoute(intent))
    }

    @Test fun oldAdvancedLinkKeepsRequestedSystemTab() {
        val intent = Intent().putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, "settings/advanced")
            .putExtra(SettingsDeepLinkContract.EXTRA_SYSTEM_TAB, "shizuku")
        val route = resolveSettingsStartRoute(intent) as SystemDashboardRoute
        assertEquals("shizuku", route.tab)
        assertTrue(route.requestId != 0L)
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @Test fun savedAdvancedNavKeyKeepsItsSerializationIdentity() {
        assertEquals(
            "de.mm20.launcher2.ui.settings.advanced.AdvancedSettingsRoute",
            AdvancedSettingsRoute.serializer().descriptor.serialName,
        )
    }

    @Test fun advancedSearchFindsTheSingleSystemEntry() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val matches = SettingsSearchRepository(context).search("advanced", android = false,
            telos = true, telosApps = true).first()
        assertEquals(1, matches.count { it.telosRoute == SettingsDeepLinkContract.ROUTE_SYSTEM })
        assertEquals(0, matches.count { it.telosRoute == "settings/advanced" })
    }
}
