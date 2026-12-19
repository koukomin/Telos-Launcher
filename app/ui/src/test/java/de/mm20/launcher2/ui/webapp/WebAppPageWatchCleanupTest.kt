package de.mm20.launcher2.ui.webapp

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class WebAppPageWatchCleanupTest {
    @Test fun cleanupOnlyRemovesTheMatchingWatchAndItsBaseline() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("telos_web_app_page_watch", Context.MODE_PRIVATE)
        prefs.edit().putString("watch:shortcut", "current").apply()
        val baseline = PageWatchBaseline("digest", "\"current\"", "Wed, 16 Dec 2026 12:00:00 GMT")
        WebAppPageWatch.saveBaseline(app, "shortcut", "current", baseline)

        WebAppPageWatch.forget(app, "shortcut", "old")
        assertEquals("current", WebAppPageWatch.token(app, "shortcut"))
        assertEquals(baseline, WebAppPageWatch.baseline(app, "shortcut", "current"))

        WebAppPageWatch.forget(app, "shortcut", "current")
        assertNull(WebAppPageWatch.token(app, "shortcut"))
        assertNull(WebAppPageWatch.baseline(app, "shortcut", "current"))
        assertFalse(prefs.contains("etag:shortcut"))
        assertFalse(prefs.contains("modified:shortcut"))
    }
}
