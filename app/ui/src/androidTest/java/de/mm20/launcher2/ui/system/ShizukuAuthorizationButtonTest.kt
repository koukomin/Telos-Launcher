package de.mm20.launcher2.ui.system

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

class ShizukuAuthorizationButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun requestIsAvailableOnlyForAnUnauthorizedRunningServer() {
        val running = mutableStateOf(false)
        val authorized = mutableStateOf(false)
        val requesting = mutableStateOf(false)
        var requests = 0
        val label = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(I18nR.string.telos_system_wifi_grant_shizuku)
        compose.setContent {
            ShizukuAuthorizationButton(running.value, authorized.value, requesting.value) { requests++ }
        }

        compose.onNodeWithText(label).assertDoesNotExist()
        compose.runOnIdle { running.value = true }
        compose.onNodeWithText(label).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, requests); requesting.value = true }
        compose.onNodeWithText(label).assertIsNotEnabled()
        compose.runOnIdle { requesting.value = false; authorized.value = true }
        compose.onNodeWithText(label).assertDoesNotExist()
    }
}
