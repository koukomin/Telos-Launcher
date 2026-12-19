package de.mm20.launcher2.ui.common

import androidx.activity.ComponentActivity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.search.Tag
import de.mm20.launcher2.ui.launcher.sheets.LauncherBottomSheetManager
import de.mm20.launcher2.ui.launcher.sheets.LocalBottomSheetManager
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FavoritesTagSelectorTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun customTagsStaySelectedAcrossExpansionUntilFavoritesAreEnabled() {
        val activity = compose.activity
        val favorites = activity.getString(I18nR.string.favorites)
        var expanded by mutableStateOf(false)
        var showFavorites by mutableStateOf(false)
        var selection by mutableStateOf<String?>("Travel")
        compose.setContent {
            val sheets = remember { LauncherBottomSheetManager(activity) }
            CompositionLocalProvider(LocalBottomSheetManager provides sheets) {
                FavoritesTagSelector(
                    tags = listOf(Tag("Travel"), Tag("Work")),
                    selectedTag = selection,
                    editButton = false,
                    reverse = false,
                    onSelectTag = { selection = it },
                    scrollState = rememberScrollState(),
                    compact = false,
                    expanded = expanded,
                    onExpand = { expanded = it },
                    showFavorites = showFavorites,
                )
            }
        }
        compose.onNodeWithText(favorites).assertDoesNotExist()
        compose.runOnIdle { expanded = true }
        compose.onNodeWithText(favorites).assertDoesNotExist()
        compose.onNodeWithText("Work").performClick()
        compose.runOnIdle { assertEquals("Work", selection) }
        compose.onNodeWithText("Work").performClick()
        compose.runOnIdle {
            assertEquals("Work", selection)
            showFavorites = true
        }
        compose.onNodeWithText(favorites).performClick()
        compose.runOnIdle { assertEquals(null, selection) }
    }
}
