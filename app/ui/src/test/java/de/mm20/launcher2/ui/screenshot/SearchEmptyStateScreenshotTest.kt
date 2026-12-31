package de.mm20.launcher2.ui.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import de.mm20.launcher2.ui.component.SearchEmptyState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * First Roborazzi screenshot tests. Baselines are recorded in CI and uploaded
 * as an artifact (see .github/workflows/visual-regression.yml) until the PNG
 * baselines are committed to the repository; after that the workflow switches
 * to verify mode.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchEmptyStateScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun searchEmptyState_light() {
        composeRule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    SearchEmptyState(query = "telos", onClear = {})
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun searchEmptyState_dark() {
        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    SearchEmptyState(query = "telos", onClear = {})
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
