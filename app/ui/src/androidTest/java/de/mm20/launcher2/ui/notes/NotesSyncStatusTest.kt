package de.mm20.launcher2.ui.notes

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class NotesSyncStatusTest {
    @Test fun missingDestinationDoesNotCountAsSuccessAndFailurePreservesPriorSuccess() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val key = "notes-status-${UUID.randomUUID()}"
        val directory = File(app.cacheDir, key).apply { mkdirs() }
        val context = object : ContextWrapper(app) {
            override fun getFilesDir(): File = directory
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                app.getSharedPreferences(key, mode)
        }
        try {
            val sync = NotesSync(context, NotesStore(context))
            assertFalse(sync.syncAll().attempted)
            assertEquals(0L, sync.settings.lastSuccessfulSync)
            assertFalse(sync.settings.lastSyncHadIssues)

            val firstSuccess = 1_000L
            sync.settings.recordSyncResult(firstSuccess, hadIssues = false)
            sync.settings.folderUri = "content://de.mm20.launcher2.nonexistent.notes.provider/tree/missing"
            val failed = sync.syncAll()
            assertTrue(failed.attempted)
            assertNotNull(failed.error)
            val reopened = NotesSyncSettings(context)
            assertEquals(firstSuccess, reopened.lastSuccessfulSync)
            assertTrue(reopened.lastSyncHadIssues)
        } finally {
            app.deleteSharedPreferences(key)
            directory.deleteRecursively()
        }
    }
}
