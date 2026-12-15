package de.mm20.launcher2.ui.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SearchEmptyStateTest {
    @get:Rule val compose = createComposeRule()

    @Test fun clearActionRemovesTheQueryAndDisappears() {
        val query = mutableStateOf("missing")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            MaterialTheme {
                SearchEmptyState(query.value, onClear = { query.value = "" })
            }
        }

        compose.onNodeWithText(context.getString(I18nR.string.ts_no_results, "missing")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.ts_clear)).performClick()
        compose.runOnIdle {
            assertEquals("", query.value)
        }
        compose.onNodeWithText(context.getString(I18nR.string.ts_clear)).assertDoesNotExist()
    }
}
