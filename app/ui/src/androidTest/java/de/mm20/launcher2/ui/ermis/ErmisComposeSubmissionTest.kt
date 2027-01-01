package de.mm20.launcher2.ui.ermis

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.comms.ermis.ErmisAccount
import de.mm20.launcher2.comms.ermis.ErmisDraft
import de.mm20.launcher2.comms.ermis.ErmisSavedDraft
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ErmisComposeSubmissionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sendLocksTheSnapshotAndFailureRestoresEditing() = verifySubmission(send = true)
    @Test fun saveLocksTheSnapshotAndFailureRestoresEditing() = verifySubmission(send = false)

    @Test fun autosaveWaitsForOptInAndKeepsTheLatestEdit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val account = ErmisAccount("a", "Account", "sender@example.com", "imap.example.com", smtpHost = "smtp.example.com")
        val saved = ErmisSavedDraft("draft", "a", "recipient@example.com", "Subject", "Original")
        val snapshots = mutableListOf<Pair<String, String>>()
        compose.setContent {
            MaterialTheme {
                ComposeDialog(listOf(account), "a", null, false, null, saved, false, {},
                    onSave = { _, _, _ -> error("Unexpected explicit save") },
                    onDiscard = { _, _ -> error("Unexpected discard") },
                    onSend = { _, _, _ -> error("Unexpected send") },
                    onAutosave = { id, draft -> snapshots += id to draft.body })
            }
        }
        val body = compose.onNodeWithTag("ermis_compose_body")
        body.performScrollTo().performTextReplacement("Before opt-in")
        compose.mainClock.advanceTimeBy(1_500)
        compose.runOnIdle { assertEquals(emptyList<Pair<String, String>>(), snapshots) }
        val auto = context.getString(I18nR.string.ermis_drafts) + " · " + context.getString(I18nR.string.wallpaper_content_auto)
        compose.onNodeWithText(auto).performScrollTo().performClick()
        body.performScrollTo().performTextReplacement("Intermediate")
        body.performTextReplacement("Latest")
        compose.mainClock.advanceTimeBy(1_500)
        compose.runOnIdle { assertEquals(listOf("draft" to "Latest"), snapshots) }
    }

    @Test fun autosaveFailureCanBeRetriedWithoutEditing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val account = ErmisAccount("a", "Account", "sender@example.com", "imap.example.com", smtpHost = "smtp.example.com")
        val saved = ErmisSavedDraft("draft", "a", "recipient@example.com", "Subject", "Original")
        val attempts = AtomicInteger()
        val snapshots = mutableListOf<Pair<String, String>>()
        compose.setContent {
            MaterialTheme {
                ComposeDialog(listOf(account), "a", null, false, null, saved, false, {},
                    onSave = { _, _, _ -> error("Unexpected explicit save") },
                    onDiscard = { _, _ -> error("Unexpected discard") },
                    onSend = { _, _, _ -> error("Unexpected send") },
                    onAutosave = { id, draft ->
                        snapshots += id to draft.body
                        if (attempts.incrementAndGet() == 1) error("synthetic failure")
                    })
            }
        }
        val auto = context.getString(I18nR.string.ermis_drafts) + " · " + context.getString(I18nR.string.wallpaper_content_auto)
        compose.onNodeWithText(auto).performScrollTo().performClick()
        compose.onNodeWithTag("ermis_compose_body").performScrollTo().performTextReplacement("Updated")
        compose.waitUntil(10_000) { attempts.get() == 1 }
        // Editing scrolls the body into view and opens the IME. The retry control
        // lives above it in the same scrollable composer, so bring it into view
        // before injecting a real touch (a semantics node can exist off-screen).
        compose.onNodeWithText(context.getString(I18nR.string.au_viewer_save_failed))
            .performScrollTo().assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText(context.getString(I18nR.string.hc_retry))
            .performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { attempts.get() == 2 }
        compose.onNodeWithText(context.getString(I18nR.string.od_saved))
            .performScrollTo().assertIsDisplayed().assertIsEnabled()
        compose.runOnIdle {
            assertEquals(listOf("draft" to "Updated", "draft" to "Updated"), snapshots)
        }
    }

    private fun verifySubmission(send: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val account = ErmisAccount("a", "Account", "sender@example.com", "imap.example.com", smtpHost = "smtp.example.com")
        val saved = ErmisSavedDraft("draft", "a", "recipient@example.com", "Subject", "Original body")
        var submitted: ErmisDraft? = null
        var finish: (() -> Unit)? = null
        var submissions = 0
        compose.setContent {
            MaterialTheme {
                ComposeDialog(listOf(account), "a", null, false, null, saved, false, {},
                    onSave = { _, draft, done -> submissions++; submitted = draft; finish = done },
                    onDiscard = { _, _ -> error("Unexpected discard") },
                    onSend = { _, draft, done -> submissions++; submitted = draft; finish = done })
            }
        }
        if (send) compose.onNodeWithText(context.getString(I18nR.string.ermis_send)).performClick()
        else compose.onNodeWithContentDescription(context.getString(I18nR.string.hc_save)).performClick()

        compose.runOnIdle { assertEquals(1, submissions); assertEquals("Original body", submitted?.body) }
        compose.onNodeWithTag("ermis_compose_body").assertIsNotEnabled()
        compose.onNodeWithText(context.getString(I18nR.string.ermis_send)).assertIsNotEnabled()
        compose.onNodeWithContentDescription(context.getString(I18nR.string.hc_save)).assertIsNotEnabled()

        compose.runOnIdle { finish!!() } // Simulates a failed operation leaving the composer open.
        compose.onNodeWithTag("ermis_compose_body").assertIsEnabled().assertTextContains("Original body").performTextReplacement("Updated body")
        compose.onNodeWithTag("ermis_compose_body").assertTextContains("Updated body")
    }
}
