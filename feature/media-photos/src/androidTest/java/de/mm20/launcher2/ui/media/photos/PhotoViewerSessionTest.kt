package de.mm20.launcher2.ui.media.photos

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test

class PhotoViewerSessionTest {
    @Test fun restoresOrderedSelectionAndRejectsInvalidToken() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolver = context.contentResolver
        val one = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "telos-session-one.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg") }))
        val two = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "telos-session-two.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg") }))
        try {
            val items = listOf(PhotoItem(two, "private name", "private folder", 123, "image/jpeg"), PhotoItem(one, "other", "folder", 456, "image/jpeg"))
            val token = PhotoViewerSession.store(context, items, 1)
            val restored = checkNotNull(PhotoViewerSession.load(context, token))
            assertEquals(listOf(two, one), restored.items.map { it.uri })
            assertEquals(1, restored.start)
            assertTrue(restored.items.all { it.name.isEmpty() && it.folder.isEmpty() })
            assertNull(PhotoViewerSession.load(context, "../../outside"))
            assertNull(PhotoViewerSession.load(context, java.util.UUID.randomUUID().toString()))
            // Expiring a session must not delete unrelated cache files.
            val unrelated = java.io.File(context.cacheDir, "unrelated-gallery-cache.json")
            try {
                unrelated.writeText("keep")
                assertNull(PhotoViewerSession.load(context, "../unrelated-gallery-cache"))
                assertEquals("keep", unrelated.readText())
            } finally { unrelated.delete() }
        } finally { resolver.delete(one, null, null); resolver.delete(two, null, null) }
    }
}
