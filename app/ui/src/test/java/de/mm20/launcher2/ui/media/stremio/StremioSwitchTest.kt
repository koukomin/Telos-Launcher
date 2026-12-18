package de.mm20.launcher2.ui.media.stremio

import android.app.Application
import de.mm20.launcher2.comms.stremio.Addon
import de.mm20.launcher2.comms.stremio.AddonManifest
import de.mm20.launcher2.comms.stremio.StremioAddons
import de.mm20.launcher2.comms.stremio.StremioClient
import de.mm20.launcher2.comms.stremio.StremioLibrary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class StremioSwitchTest {
    @Test fun addOnsStayWithTheirOriginalOwnerAcrossRestarts() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("stremio_account", 0)
        fun open(email: String?): StremioAddons {
            prefs.edit().putString("email", email).apply()
            return StremioAddons(app, StremioClient())
        }
        open("A@example.test").upsert(listOf(Addon("https://a.test", AddonManifest("a", "A"))))
        assertTrue(open(null).addons.value.isEmpty())
        val second = open("b@example.test")
        assertTrue(second.addons.value.isEmpty())
        second.upsert(listOf(Addon("https://b.test", AddonManifest("b", "B"))))
        assertEquals("A", open("a@example.test").addons.value.single().name)
        assertEquals("B", open("b@example.test").addons.value.single().name)
    }

    @Test fun delayedSaveAfterSwitchIsIgnored() = runBlocking {
        val library = StremioLibrary(RuntimeEnvironment.getApplication())
        library.activateAccount("a@example.test", "a1")
        library.activateAccount("b@example.test", "b1")
        library.setSaved("movie", "old", "Old", null, true, "a1")
        library.setSaved("movie", "new", "New", null, true, "b1")
        assertEquals(listOf("new"), library.library.value.map { it.id })
    }
}
