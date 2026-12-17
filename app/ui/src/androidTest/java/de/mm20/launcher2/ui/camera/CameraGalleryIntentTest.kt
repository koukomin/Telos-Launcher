package de.mm20.launcher2.ui.camera

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.ui.media.docs.ViewerRoute
import de.mm20.launcher2.ui.settings.resolveSettingsStartRoute
import org.junit.Assert.*
import org.junit.Test

class CameraGalleryIntentTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun cameraOpensPhotosInTheExistingViewerTaskOnEachRequest() {
        val first = cameraGalleryIntent(context, emptySet())
        val second = cameraGalleryIntent(context, emptySet())
        assertTrue(first.filterEquals(second))
        assertEquals("de.mm20.launcher2.ui.settings.TelosApp_viewer", first.component?.className)
        assertEquals("telos-task://app/viewer", first.dataString)
        assertNotEquals(resolveSettingsStartRoute(first), resolveSettingsStartRoute(second))
        assertTrue(resolveSettingsStartRoute(first) is CameraGalleryRoute)
    }

    @Test
    fun disabledViewerUsesTheSystemGalleryAndLegacyRouteRemembersItsTab() {
        val external = cameraGalleryIntent(context, setOf("telos_viewer_app://viewer"))
        assertEquals(Intent.ACTION_MAIN, external.action)
        assertTrue(external.selector?.hasCategory(Intent.CATEGORY_APP_GALLERY) == true)
        val legacy = Intent().putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_PHOTOS)
        assertEquals(ViewerRoute, resolveSettingsStartRoute(legacy))
    }
}
