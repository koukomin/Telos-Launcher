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
        compose.onNodeWithContentDescription("Search remotes").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("intern")
        compose.onNodeWithText("Google Drive").assertDoesNotExist()
        compose.onNodeWithText("Internxt", substring = true).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("internxt", provider) }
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
        compose.onNodeWithText("File versioning").assertDoesNotExist()
        compose.onNodeWithText("Advanced settings", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("File versioning").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Max versions").assertDoesNotExist()
        compose.onNode(isToggleable() and hasAnySibling(hasText("File versioning"))).performClick()
        compose.onNodeWithText("Max versions").performScrollTo().assertIsDisplayed()
    }
}
