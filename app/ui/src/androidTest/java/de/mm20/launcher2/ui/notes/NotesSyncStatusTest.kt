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
            assertTrue(failed.destinations.getValue(NotesSyncTarget.Folder).hadIssues)
            val reopened = NotesSyncSettings(context)
            assertEquals(firstSuccess, reopened.lastSuccessfulSync)
            assertTrue(reopened.lastSyncHadIssues)
            assertEquals(true, reopened.destinationStatus[NotesSyncTarget.Folder])

            // A retry must not run or erase the other destination's result, or advance
            // the timestamp for the last completely successful full run.
            reopened.recordDestinationStatus(NotesSyncTarget.Nextcloud, false)
            val retry = sync.retry(NotesSyncTarget.Folder)
            assertEquals(setOf(NotesSyncTarget.Folder), retry.destinations.keys)
            assertEquals(false, reopened.destinationStatus[NotesSyncTarget.Nextcloud])
            assertEquals(firstSuccess, reopened.lastSuccessfulSync)
            assertFalse(sync.retry(NotesSyncTarget.Nextcloud).attempted)
            assertEquals(true, reopened.destinationStatus[NotesSyncTarget.Folder])

            reopened.folderUri = null
            assertFalse(reopened.destinationStatus.containsKey(NotesSyncTarget.Folder))
            reopened.ncUrl = "https://example.invalid"
            assertFalse(reopened.destinationStatus.containsKey(NotesSyncTarget.Nextcloud))
        } finally {
            app.deleteSharedPreferences(key)
            directory.deleteRecursively()
        }
    }
}
