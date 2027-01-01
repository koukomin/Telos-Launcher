package de.mm20.launcher2.ui.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import de.mm20.launcher2.ui.component.SearchEmptyState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Roborazzi screenshot tests. Baselines are committed under
 * `app/ui/src/test/screenshots` (see `roborazzi.outputDir` in
 * `app/ui/build.gradle.kts`) and verified in CI by
 * `.github/workflows/visual-regression.yml`. Regenerate them only through
 * that workflow's manual `mode=record` run so the recording environment
 * matches the Ubuntu verify runs; never record baselines locally.
 *
 * The fixed color schemes (no dynamic color) and the pinned device
 * qualifiers keep the rendering deterministic across runs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class SearchEmptyStateScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun searchEmptyState_light() {
        capture(dark = false) {
            SearchEmptyState(query = "telos", onClear = {})
        }
    }

    @Test
    fun searchEmptyState_dark() {
        capture(dark = true) {
            SearchEmptyState(query = "telos", onClear = {})
        }
    }

    @Test
    fun searchEmptyState_blankQuery_light() {
        capture(dark = false) {
            SearchEmptyState(query = "", onClear = {})
        }
    }

    @Test
    fun searchEmptyState_longQuery_dark() {
        capture(dark = true) {
            SearchEmptyState(
                query = "a very long search query that should wrap onto multiple lines",
                onClear = {},
            )
        }
    }

    private fun capture(dark: Boolean, content: @Composable () -> Unit) {
        composeRule.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    content()
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
