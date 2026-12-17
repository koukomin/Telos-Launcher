package de.mm20.launcher2.ui.launcher.scaffold.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.search.SearchFilters
import org.junit.Rule
import org.junit.Test

class DrawerMediaPagerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun swipeAndButtonsOpenMediaAndSearchChangesReturnToResults() {
        var query by mutableStateOf("")
        var filters by mutableStateOf(SearchFilters())
        var focused by mutableStateOf(false)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mediaLabel = "${context.getString(I18nR.string.preference_clockwidget_music_part)} · ${context.getString(I18nR.string.hc_favorites)}"
        val searchLabel = context.getString(I18nR.string.hc_search)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                DrawerMediaPager(
                    modifier = Modifier.fillMaxSize(),
                    query = query,
                    filters = filters,
                    isActive = true,
                    searchFocused = focused,
                    clearSearchFocus = { focused = false },
                    searchContent = { Text("search fixture", Modifier.fillMaxSize().testTag("search-page")) },
                    mediaContent = { Text("media fixture", Modifier.fillMaxSize().testTag("media-page")) },
                )
            }
        }
        compose.onNodeWithTag("search-page").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("media-page").assertIsDisplayed()
        compose.runOnIdle { query = "radio" }
        compose.onNodeWithTag("search-page").assertIsDisplayed()
        compose.onNodeWithText(mediaLabel).performClick()
        compose.onNodeWithTag("media-page").assertIsDisplayed()
        compose.runOnIdle { filters = filters.copy(apps = false) }
        compose.onNodeWithTag("search-page").assertIsDisplayed()
        compose.onNodeWithText(mediaLabel).performClick()
        compose.onNodeWithText(searchLabel).performClick()
        compose.onNodeWithTag("search-page").assertIsDisplayed()
        compose.onNodeWithText(mediaLabel).performClick()
        compose.runOnIdle { focused = true }
        compose.onNodeWithTag("search-page").assertIsDisplayed()
    }
}
