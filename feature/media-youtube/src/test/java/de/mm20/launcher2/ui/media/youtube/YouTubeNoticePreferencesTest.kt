package de.mm20.launcher2.ui.media.youtube

import android.app.Application
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class YouTubeNoticePreferencesTest {
    @Test fun eachSourceAcknowledgesTheNoticeIndependentlyAndPersists() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("telos_youtube_use_notice", Context.MODE_PRIVATE).edit().clear().commit()
        val notice = YouTubeNoticePreferences(context)
        assertFalse(notice.seen(true))
        assertFalse(notice.seen(false))
        notice.acknowledge(true)
        val restored = YouTubeNoticePreferences(context)
        assertTrue(restored.seen(true))
        assertFalse(restored.seen(false))
        restored.acknowledge(false)
        assertTrue(notice.seen(false))
    }
}
