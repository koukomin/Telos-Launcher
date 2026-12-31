package de.mm20.launcher2.ui.files

import de.mm20.launcher2.services.files.FsEntry

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.ListDensityControl
import de.mm20.launcher2.ui.component.rememberCompactList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ListDensityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun densityChoicePersistsAndIsIndependentForEachApp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val key = "density_test_" + java.util.UUID.randomUUID()
        val otherKey = key + "_other"
        val prefs = context.getSharedPreferences("telos_list_density", android.content.Context.MODE_PRIVATE)
        val currentKey = mutableStateOf(key)
        val visible = mutableStateOf(true)
        val list = context.getString(I18nR.string.hf_files_list_view)
        val compact = context.getString(I18nR.string.desktop_theme_density_compact)
        val comfort = context.getString(I18nR.string.desktop_theme_density_comfort)
        try {
            compose.setContent {
                MaterialTheme {
                    if (visible.value) {
                        val (value, setValue) = rememberCompactList(currentKey.value)
                        ListDensityControl(value, setValue)
                    }
                }
            }
            compose.onNodeWithText("$list · $comfort").performClick()
            compose.onNodeWithText("$list · $compact").performClick()
            compose.runOnIdle { visible.value = false }
            compose.runOnIdle { visible.value = true }
            compose.onNodeWithText("$list · $compact").assertIsDisplayed()
            compose.runOnIdle { currentKey.value = otherKey }
            compose.onNodeWithText("$list · $comfort").assertIsDisplayed()
            compose.runOnIdle { currentKey.value = key }
            compose.onNodeWithText("$list · $compact").assertIsDisplayed()
        } finally {
            prefs.edit().remove(key).remove(otherKey).commit()
        }
    }

    @Test fun compactFileRowKeepsTouchTargetAndActionAtLargeFont() {
        var clicks = 0
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                MaterialTheme {
                    FileRow(
                        FsEntry("/tmp/document.txt", "document.txt", false, 1024, 0),
                        selected = false, rootMode = false, onClick = { clicks++ }, onLongClick = {},
                        modifier = Modifier.testTag("file-row"), compact = true,
                    )
                }
            }
        }
        compose.onNodeWithTag("file-row").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("document.txt").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, clicks) }
    }
}
