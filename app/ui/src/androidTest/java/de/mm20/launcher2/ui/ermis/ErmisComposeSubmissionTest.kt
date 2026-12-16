package de.mm20.launcher2.ui.ermis

import androidx.compose.material3.MaterialTheme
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
        var attempts = 0
        compose.setContent {
            MaterialTheme {
                ComposeDialog(listOf(account), "a", null, false, null, saved, false, {},
                    onSave = { _, _, _ -> error("Unexpected explicit save") },
                    onDiscard = { _, _ -> error("Unexpected discard") },
                    onSend = { _, _, _ -> error("Unexpected send") },
                    onAutosave = { _, _ -> attempts++; if (attempts == 1) error("synthetic failure") })
            }
        }
        val auto = context.getString(I18nR.string.ermis_drafts) + " · " + context.getString(I18nR.string.wallpaper_content_auto)
        compose.onNodeWithText(auto).performScrollTo().performClick()
        compose.onNodeWithTag("ermis_compose_body").performScrollTo().performTextReplacement("Updated")
        compose.waitUntil(10_000) { attempts == 1 }
        compose.onNodeWithText(context.getString(I18nR.string.au_viewer_save_failed)).assertIsEnabled()
        compose.onNodeWithText(context.getString(I18nR.string.hc_retry)).performClick()
        compose.waitUntil(10_000) { attempts == 2 }
        compose.onNodeWithText(context.getString(I18nR.string.od_saved)).assertIsEnabled()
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
