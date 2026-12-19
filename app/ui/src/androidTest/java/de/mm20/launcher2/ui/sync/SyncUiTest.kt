package de.mm20.launcher2.ui.sync

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import de.mm20.launcher2.i18n.R as I18nR
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SyncUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun trashTabsSelectTheRequestedView() {
        var selected = -1
        compose.setContent {
            var tab by remember { mutableIntStateOf(0) }
            MaterialTheme {
                SyncHistoryTabs(tab, true) { tab = it; selected = it }
            }
        }
        compose.onNodeWithText("Telos Sync").performClick()
        compose.runOnIdle { assertEquals(1, selected) }
        compose.onNodeWithText("Versions").performClick()
        compose.runOnIdle { assertEquals(2, selected) }
        compose.onNodeWithText("Kados").performClick()
        compose.runOnIdle { assertEquals(0, selected) }
    }

    @Test fun gallerySearchAndSelection() {
        var provider = ""
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RemoteGallery(emptyMap()) { provider = it }
                }
            }
        }
        compose.onNodeWithContentDescription(InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.hc_search)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("intern")
        compose.onNodeWithText("Google Drive").assertDoesNotExist()
        compose.onNodeWithText("Internxt", substring = true).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("internxt", provider) }
    }

    @Test fun conflictSelectorChoosesSourcePolicy() {
        var selected = Conflict.KEEP_BOTH
        compose.setContent {
            MaterialTheme { ConflictSelector(Conflict.KEEP_BOTH) { selected = it } }
        }
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.tsync_prefer_source_label)
        compose.onNodeWithText(label).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Conflict.LOCAL, selected) }
    }

    @Test fun fileSamplesShowTextOrUnavailableMessage() {
        compose.setContent {
            MaterialTheme { Column { FileSample("Left", "Version A"); FileSample("Right", null) } }
        }
        compose.onNodeWithText("Version A").assertIsDisplayed()
        val message = InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.tsync_sample_unavailable)
        compose.onNodeWithText(message).assertIsDisplayed()
    }

    @Test fun capabilityExplanationsAreCollapsedUntilRequested() {
        compose.setContent { MaterialTheme { Column { CapabilityHelp() } } }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val explanation = context.getString(I18nR.string.tsync_capability_history)
        compose.onNodeWithText(explanation).assertDoesNotExist()
        compose.onNodeWithText(context.getString(I18nR.string.hc_more), substring = true).performClick()
        compose.onNodeWithText(explanation).assertIsDisplayed()
    }

    @Test fun validJobCanBeSavedAndPreviewed() {
        var previewed: SyncJob? = null
        val job = SyncJob(name = "Photos", local = "/storage/emulated/0/Photos", remote = "drive:Photos")
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    JobEditor(job, listOf("drive"), preview = { previewed = it }) {}
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val label = context.getString(I18nR.string.hc_save) + " · " + context.getString(I18nR.string.pdft_preview)
        compose.onNodeWithText(label).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(job, previewed) }
    }

    @Test fun guidedSetupKeepsFoldersWhenMovingBetweenSteps() {
        val job = SyncJob(name = "Photos", local = "/storage/emulated/0/Photos", remote = "drive:Photos")
        compose.setContent {
            MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { JobEditor(job, listOf("drive"), guided = true) {} } }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(I18nR.string.action_next)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(I18nR.string.websearch_dialog_advanced), substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.hc_back)).performScrollTo().performClick()
        compose.onNodeWithText(job.local).performScrollTo().assertIsDisplayed()
    }

    @Test fun compactJobCardKeepsPreviewAndEditReachableAtLargeFont() {
        var previewed = false
        var edited = false
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    Column(Modifier.width(280.dp).verticalScroll(rememberScrollState())) {
                        SyncJobCard(
                            SyncJob(name = "Photos", local = "/storage/emulated/0/Photos", remote = "drive:Photos"),
                            running = false, progress = null, sync = {}, preview = { previewed = true },
                            edit = { edited = true }, history = {}, move = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Preview").performScrollTo().performClick()
        compose.onNodeWithContentDescription("More").performScrollTo().performClick()
        compose.onNodeWithText("Edit").performClick()
        compose.runOnIdle {
            assertEquals(true, previewed)
            assertEquals(true, edited)
        }
    }

    @Test fun advancedSettingsStartCollapsedAndVersionsOff() {
        val job = SyncJob()
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { JobEditor(job, emptyList()) {} }
            }
        }
        compose.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.pdft_files) + " · " + InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.hf_store_versions)).assertDoesNotExist()
        compose.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.websearch_dialog_advanced), substring = true).performScrollTo().performClick()
        compose.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.pdft_files) + " · " + InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.hf_store_versions)).performScrollTo().assertIsDisplayed()
        val maxVersions = InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.tsync_max_versions_label)
        compose.onNodeWithText(maxVersions).assertDoesNotExist()
        val versioning = InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.pdft_files) + " · " +
            InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.hf_store_versions)
        compose.onNode(isToggleable() and hasContentDescription(versioning)).performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText(maxVersions).performScrollTo().assertIsDisplayed()
    }
}
