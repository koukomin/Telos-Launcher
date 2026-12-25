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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.search.SearchFilters
import org.junit.Rule
import org.junit.Test

class DrawerMediaPagerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun swipeLeftOpensMediaWithoutTabBarAndSearchChangesReturnToResults() {
        var query by mutableStateOf("")
        var filters by mutableStateOf(SearchFilters())
        var focused by mutableStateOf(false)
        var openMediaSignal by mutableStateOf(0)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mediaLabel = "${context.getString(I18nR.string.preference_clockwidget_music_part)} · ${context.getString(I18nR.string.hc_favorites)}"
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                DrawerMediaPager(
                    modifier = Modifier.fillMaxSize(),
                    query = query,
                    filters = filters,
                    isActive = true,
                    searchFocused = focused,
                    clearSearchFocus = { focused = false },
                    openMediaSignal = openMediaSignal,
                    searchContent = { Text("search fixture", Modifier.fillMaxSize().testTag("search-page")) },
                    mediaContent = { _ -> Text("media fixture", Modifier.fillMaxSize().testTag("media-page")) },
                )
            }
        }
        compose.onNodeWithText(mediaLabel).assertDoesNotExist()
        compose.onNodeWithTag("search-page").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("media-page").assertIsDisplayed()
        compose.runOnIdle { query = "radio" }
        compose.onNodeWithTag("search-page").assertIsDisplayed()
        compose.runOnIdle { openMediaSignal++ }
        compose.onNodeWithTag("media-page").assertIsDisplayed()
        compose.runOnIdle { filters = filters.copy(apps = false) }
        compose.onNodeWithTag("search-page").assertIsDisplayed()
        compose.runOnIdle { openMediaSignal++ }
        compose.onNodeWithTag("media-page").performTouchInput { swipeRight() }
        compose.onNodeWithTag("search-page").assertIsDisplayed()
        compose.runOnIdle { openMediaSignal++ }
        compose.runOnIdle { focused = true }
        compose.onNodeWithTag("search-page").assertIsDisplayed()
    }
}
