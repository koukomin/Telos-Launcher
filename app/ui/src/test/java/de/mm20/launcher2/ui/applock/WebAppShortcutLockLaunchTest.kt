package de.mm20.launcher2.ui.applock

import android.app.Application
import de.mm20.launcher2.webapp.WebAppLockLaunchContract
import de.mm20.launcher2.webappshortcuts.WebAppShortcutDeserializer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class WebAppShortcutLockLaunchTest {
    @Test fun shortcutChecksTheLockBeforeEitherRendererCanOpen() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        for (renderer in listOf("", "com.example.browser", "telos-reader:tor", "telos-reader:wireguard")) {
            val shortcut = requireNotNull(WebAppShortcutDeserializer().deserialize(
                """{"id":"example","label":"Example","url":"https://example.com","rendererPackage":"$renderer"}""",
            ))
            assertTrue(shortcut.launch(context, null))
            val intent = shadowOf(context).nextStartedActivity
            assertEquals(WebAppLockLaunchContract.ACTIVITY_CLASS_NAME, intent.component?.className)
            assertEquals(shortcut.key, intent.getStringExtra(WebAppLockLaunchContract.EXTRA_KEY))
        }
    }
}
