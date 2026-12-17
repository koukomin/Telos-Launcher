package de.mm20.launcher2.ui.apps

import android.app.Application
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.ui.media.hub.MediaHubRoute
import de.mm20.launcher2.ui.settings.resolveSettingsStartRoute
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class FavoriteMediaIntentTest {
    @Test fun favoriteChannelOpensTheActualMediaTvRoute() {
        val intent = favoriteTvIntent(RuntimeEnvironment.getApplication(), "channel-1")
        assertEquals(MediaHubRoute("tv"), resolveSettingsStartRoute(intent))
        assertEquals("channel-1", intent.getStringExtra(SettingsDeepLinkContract.EXTRA_MEDIA_CHANNEL))
    }
}
