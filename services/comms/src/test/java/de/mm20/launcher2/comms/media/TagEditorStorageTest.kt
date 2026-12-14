package de.mm20.launcher2.comms.media

import android.content.ContextWrapper
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.FileNotFoundException
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class TagEditorStorageTest {
    @Test fun unavailableBackupDirectoryReturnsFailureWithoutEditing() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val notDirectory = File.createTempFile("tag-test", ".tmp", app.cacheDir)
        try {
            val context = object : ContextWrapper(app) {
                override fun getNoBackupFilesDir(): File = notDirectory
            }
            assertFalse(TagEditor.write(context, Uri.parse("content://music/1"), TagEditor.Tags(title = "New")))
            assertFalse(TagEditor.writeCover(context, Uri.parse("content://music/1"), byteArrayOf(1), "image/jpeg"))
        } finally {
            notDirectory.delete()
        }
    }

    @Test fun inaccessibleCoverIsReportedWithoutTouchingTheAudio() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        var attemptedRead = false
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri): String = "image/jpeg"
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                attemptedRead = true
                throw SecurityException("denied")
            }
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        }
        registerProvider("unreadable-cover", provider)
        assertFalse(TagEditor.writeCoverFromUri(app, Uri.parse("content://unregistered-audio/1"), Uri.parse("content://unreadable-cover/1")))
        assertTrue(attemptedRead)
    }

    @Test fun failedRestoreKeepsOriginalForExport() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val audio = File.createTempFile("song", ".mp3", app.cacheDir)
        val destination = File.createTempFile("recovered", ".mp3", app.cacheDir)
        val original = "original audio bytes".toByteArray()
        audio.writeBytes(original)
        val before = MusicTagRecovery.list(app).toSet()
        registerProvider("broken-music", fileProvider(audio, denyRestore = true))
        registerProvider("recovery-export", fileProvider(destination, denyRestore = false))
        try {
            assertArrayEquals(original, app.contentResolver.openInputStream(Uri.parse("content://broken-music/song"))!!.use { it.readBytes() })
            var editAttempted = false
            val ok = TagEditor.safeEdit(app, Uri.parse("content://broken-music/song")) {
                editAttempted = true
                audio.writeBytes("damaged".toByteArray())
                false
            }
            assertFalse(ok)
            assertTrue(editAttempted)
            val created = MusicTagRecovery.list(app).filterNot { it in before }
            assertEquals(1, created.size)
            val backup = File(File(app.noBackupFilesDir, "music-tag-recovery"), created.single())
            assertArrayEquals(original, backup.readBytes())
            assertTrue(MusicTagRecovery.export(app, created.single(), Uri.parse("content://recovery-export/file")))
            assertArrayEquals(original, destination.readBytes())
            assertFalse(backup.exists())
        } finally {
            audio.delete()
            destination.delete()
        }
    }

    @Test fun successfulRestoreRemovesRecoveryCopy() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val audio = File.createTempFile("song", ".mp3", app.cacheDir)
        val original = "original audio bytes".toByteArray()
        audio.writeBytes(original)
        val before = MusicTagRecovery.list(app).toSet()
        registerProvider("recoverable-music", fileProvider(audio, denyRestore = false))
        try {
            var editAttempted = false
            assertFalse(TagEditor.safeEdit(app, Uri.parse("content://recoverable-music/song")) {
                editAttempted = true
                audio.writeBytes("damaged".toByteArray())
                false
            })
            assertTrue(editAttempted)
            assertArrayEquals(original, audio.readBytes())
            assertEquals(before, MusicTagRecovery.list(app).toSet())
        } finally {
            audio.delete()
        }
    }

    @Test fun failedExportKeepsRecoveryCopy() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val audio = File.createTempFile("song", ".mp3", app.cacheDir)
        val destination = File.createTempFile("failed-export", ".mp3", app.cacheDir)
        val original = "original audio bytes".toByteArray()
        audio.writeBytes(original)
        registerProvider("export-source", fileProvider(audio, denyRestore = false))
        registerProvider("denied-export", fileProvider(destination, denyRestore = true))
        val backup = MusicTagRecovery.create(app, Uri.parse("content://export-source/song"))!!
        try {
            assertFalse(MusicTagRecovery.export(app, backup.name, Uri.parse("content://denied-export/file")))
            assertTrue(backup.exists())
            assertArrayEquals(original, backup.readBytes())
        } finally {
            backup.delete()
            audio.delete()
            destination.delete()
        }
    }

    @Test fun silentlyCorruptedExportKeepsRecoveryCopy() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val audio = File.createTempFile("song", ".mp3", app.cacheDir)
        val destination = File.createTempFile("bad-export", ".mp3", app.cacheDir)
        val original = "original audio bytes".toByteArray()
        audio.writeBytes(original)
        val uri = Uri.parse("content://silent-export/file")
        registerProvider("silent-source", fileProvider(audio, denyRestore = false))
        registerProvider("silent-export", fileProvider(destination, denyRestore = false))
        shadowOf(app.contentResolver).registerOutputStream(uri, object : OutputStream() {
            override fun write(value: Int) = Unit
        })
        val backup = MusicTagRecovery.create(app, Uri.parse("content://silent-source/song"))!!
        try {
            assertTrue(MusicTagRecovery.list(app).contains(backup.name))
            assertFalse(MusicTagRecovery.export(app, backup.name, uri))
            assertArrayEquals(original, backup.readBytes())
        } finally {
            backup.delete()
            audio.delete()
            destination.delete()
        }
    }

    private fun fileProvider(file: File, denyRestore: Boolean) = object : ContentProvider() {
        override fun onCreate() = true
        override fun getType(uri: Uri): String = "audio/mpeg"
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (mode != "r" && mode != "rw" && denyRestore) throw FileNotFoundException("restore denied")
            val flags = when (mode) {
                "r" -> ParcelFileDescriptor.MODE_READ_ONLY
                "rw" -> ParcelFileDescriptor.MODE_READ_WRITE
                else -> ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE
            }
            return ParcelFileDescriptor.open(file, flags)
        }
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf("song.mp3")) }
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private fun registerProvider(authority: String, provider: ContentProvider) {
        provider.attachInfo(RuntimeEnvironment.getApplication(), ProviderInfo().apply {
            this.authority = authority
            exported = true
        })
        ShadowContentResolver.registerProviderInternal(authority, provider)
    }
}
