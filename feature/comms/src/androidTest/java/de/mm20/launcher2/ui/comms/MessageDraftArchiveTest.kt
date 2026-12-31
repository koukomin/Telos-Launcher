package de.mm20.launcher2.ui.comms

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Uses a disposable test directory; never touches the user's draft archive. */
class MessageDraftArchiveTest {
    @Test fun encryptedDraftSurvivesArchiveRecreationAndDeletion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.noBackupFilesDir, "draft_test_${java.util.UUID.randomUUID()}")
        try {
            val draft = MessageDraft("private draft", emptyList())
            assertTrue(MessageDraftArchive(context, dir).save(mapOf("recipient" to draft), emptySet()))
            val data = File(dir, "drafts.enc").readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(data.contains("private draft"))
            assertFalse(data.contains("recipient"))
            assertEquals(draft, MessageDraftArchive(context, dir).load().drafts["recipient"])
            assertTrue(MessageDraftArchive(context, dir).save(emptyMap(), emptySet()))
            assertTrue(MessageDraftArchive(context, dir).load().drafts.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
