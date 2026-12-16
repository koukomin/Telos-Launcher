package de.mm20.launcher2.ui.media.video

import android.content.Intent
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.comms.media.PlaylistWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPlayerIntentsTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun singleFileUsesChosenPlayerAndPreservesReadAccess() {
        val originalPreference = PlayerChoice.isolated(context)
        val uri = Uri.parse("content://example.test/recording")
        try {
            for ((isolated, activity) in listOf(
                false to VideoPlayerActivity::class.java,
                true to IsolatedVideoPlayerActivity::class.java,
            )) {
                PlayerChoice.setIsolated(context, isolated)
                val intent = videoFileIntent(context, uri)
                assertEquals(activity.name, intent.component?.className)
                assertEquals(uri, intent.data)
                assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            }
        } finally {
            PlayerChoice.setIsolated(context, originalPreference)
        }
    }

    @Test
    fun boundedPlaylistKeepsSelectedUriAndTitleTogether() {
        val items = (0..1_000).toList()
        val selected = 867
        val intent = videoPlaylistIntent(
            context, items, selected,
            { Uri.parse("content://example.test/video/$it") },
            { "Video $it" },
        )
        val uris = requireNotNull(intent.getStringArrayListExtra(VideoPlayerActivity.EXTRA_URIS))
        val titles = requireNotNull(intent.getStringArrayListExtra(VideoPlayerActivity.EXTRA_TITLES))
        val index = intent.getIntExtra(VideoPlayerActivity.EXTRA_INDEX, -1)
        assertEquals(PlaylistWindow.DEFAULT_MAX, uris.size)
        assertEquals(uris.size, titles.size)
        assertEquals("content://example.test/video/$selected", uris[index])
        assertEquals("Video $selected", titles[index])
    }
}
