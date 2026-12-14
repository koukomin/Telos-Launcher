package de.mm20.launcher2.comms.media

import android.content.ContextWrapper
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class TagEditorStorageTest {
    @Test fun unavailableBackupDirectoryReturnsFailureWithoutEditing() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val notDirectory = File.createTempFile("tag-test", ".tmp", app.cacheDir)
        try {
            val context = object : ContextWrapper(app) {
                override fun getCacheDir(): File = notDirectory
            }
            assertFalse(TagEditor.write(context, Uri.parse("content://music/1"), TagEditor.Tags(title = "New")))
            assertFalse(TagEditor.writeCover(context, Uri.parse("content://music/1"), byteArrayOf(1), "image/jpeg"))
        } finally {
            notDirectory.delete()
        }
    }

    @Test fun inaccessibleCoverIsReportedWithoutTouchingTheAudio() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri): String = "image/jpeg"
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = throw SecurityException("denied")
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        }
        ShadowContentResolver.registerProviderInternal("unreadable-cover", provider)
        assertFalse(TagEditor.writeCoverFromUri(app, Uri.parse("content://unregistered-audio/1"), Uri.parse("content://unreadable-cover/1")))
    }
}
