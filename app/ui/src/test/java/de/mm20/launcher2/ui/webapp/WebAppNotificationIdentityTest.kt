package de.mm20.launcher2.ui.webapp

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class WebAppNotificationIdentityTest {
    @Test fun sameTagIsReplacedOnlyForTheSameShortcut() {
        val context = RuntimeEnvironment.getApplication()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        fun post(key: String, tag: String, title: String) {
            manager.notify(webAppNotificationTag(key, "https://example.com", tag), 0,
                Notification.Builder(context, "web_apps").setContentTitle(title).build())
        }
        post("first", "message", "old")
        post("second", "message", "other")
        post("first", "message", "new")
        assertEquals(2, manager.activeNotifications.size)
        assertEquals(setOf("new", "other"), manager.activeNotifications.map {
            it.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        }.toSet())
    }

    @Test fun emptyTagsRemainDistinctAndDifferentIdentitiesDoNotCollide() {
        assertNotEquals(webAppNotificationTag("first", "url", ""), webAppNotificationTag("first", "url", null))
        assertNotEquals(webAppNotificationTag("first", "url", "Aa"), webAppNotificationTag("first", "url", "BB"))
        assertNotEquals(webAppNotificationTag("same", "url", "tag"), webAppNotificationTag(null, "same", "tag"))
        assertNotEquals(webAppNotificationTag("a:b", "url", "c"), webAppNotificationTag("a", "url", "b:c"))
    }
}
