package de.mm20.launcher2.ui.apps

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import de.mm20.launcher2.i18n.R as I18nR

class DexOptimizationTabTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun scanAndOptimizationDisableActionsWithoutBlockingAdvancedSettings() {
        val scanning = mutableStateOf(true)
        val running = mutableStateOf(false)
        var optimizeRequests = 0
        var trimRequests = 0
        var advancedRequests = 0
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val advanced = targetContext.getString(I18nR.string.preference_category_advanced)
        val countLabel = targetContext.getString(I18nR.string.apps_dex_optimized_count, 0, 0)
        val optimizeLabel = targetContext.getString(I18nR.string.apps_dex_speed_profile)
        val trimLabel = targetContext.getString(I18nR.string.apps_dex_trim_bg)

        compose.setContent {
            MaterialTheme {
                DexOptimizationTabContent(
                    auditReport = null,
                    isScanning = scanning.value,
                    isRunning = running.value,
                    onOptimize = { optimizeRequests++ },
                    onTrim = { trimRequests++ },
                    onAdvanced = { advancedRequests++ },
                    onOptimizeApp = { error("No app rows are expected for a missing report") },
                )
            }
        }

        compose.onNodeWithText(countLabel).assertIsDisplayed()
        val optimize = compose.onNodeWithText(optimizeLabel)
        val trim = compose.onNodeWithText(trimLabel)
        optimize.assertIsNotEnabled()
        trim.assertIsNotEnabled()
        compose.onNodeWithText(advanced).assertIsEnabled().performClick()

        compose.runOnIdle {
            assertEquals(1, advancedRequests)
            assertEquals(0, optimizeRequests)
            assertEquals(0, trimRequests)
            scanning.value = false
            running.value = true
        }
        optimize.assertIsNotEnabled()
        trim.assertIsNotEnabled()
        compose.runOnIdle { running.value = false }

        optimize.assertIsEnabled().performClick()
        trim.assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, optimizeRequests)
            assertEquals(1, trimRequests)
        }
    }
}
