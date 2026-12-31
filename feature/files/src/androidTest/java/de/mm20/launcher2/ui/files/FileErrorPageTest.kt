package de.mm20.launcher2.ui.files

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FileErrorPageTest {
    @get:Rule val compose = createComposeRule()

    @Test fun retryKeepsTheRootOptionAndPreventsDuplicateRequests() {
        val retrying = mutableStateOf(false)
        var attempts = 0
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            MaterialTheme {
                ErrorPage(
                    error = "Unavailable",
                    rootMode = false,
                    retrying = retrying.value,
                    onRetry = { attempts++; retrying.value = true },
                    onRoot = {},
                )
            }
        }

        compose.onNodeWithText("Unavailable").assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.hc_open_with_root_explorer)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.hc_retry)).performClick().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, attempts) }
        compose.onNodeWithText(context.getString(I18nR.string.hc_open_with_root_explorer)).assertIsNotEnabled()
    }
}
