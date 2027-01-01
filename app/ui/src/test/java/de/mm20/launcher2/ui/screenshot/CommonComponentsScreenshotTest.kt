package de.mm20.launcher2.ui.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import de.mm20.launcher2.ui.component.Banner
import de.mm20.launcher2.ui.component.SmallMessage
import de.mm20.launcher2.ui.component.TelosSearchBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot coverage for the shared ui-common components every virtual
 * app inherits, including a fontScale=2.0 case so large-text layout is
 * verified deterministically instead of only on a device. Same recording
 * rules as [SearchEmptyStateScreenshotTest]: baselines only via the
 * visual-regression workflow's record mode.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class CommonComponentsScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun banner_light() {
        capture(dark = false) {
            Banner(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                text = "A new version is available with theme improvements.",
                icon = android.R.drawable.ic_dialog_info,
                primaryAction = { TextButton(onClick = {}) { Text("Update") } },
                secondaryAction = { TextButton(onClick = {}) { Text("Later") } },
            )
        }
    }

    @Test
    fun banner_dark() {
        capture(dark = true) {
            Banner(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                text = "A new version is available with theme improvements.",
                icon = android.R.drawable.ic_dialog_info,
                primaryAction = { TextButton(onClick = {}) { Text("Update") } },
                secondaryAction = { TextButton(onClick = {}) { Text("Later") } },
            )
        }
    }

    @Test
    fun smallMessage_light() {
        capture(dark = false) {
            SmallMessage(
                modifier = Modifier.padding(16.dp),
                icon = android.R.drawable.ic_dialog_info,
                text = "Sync completed",
            )
        }
    }

    @Test
    fun smallMessage_dark() {
        capture(dark = true) {
            SmallMessage(
                modifier = Modifier.padding(16.dp),
                icon = android.R.drawable.ic_dialog_info,
                text = "Sync completed",
            )
        }
    }

    @Test
    fun telosSearchBar_empty_light() {
        capture(dark = false) {
            TelosSearchBar(value = "", onValueChange = {}, placeholder = "Search apps")
        }
    }

    @Test
    fun telosSearchBar_filled_dark() {
        capture(dark = true, settleAnimations = true) {
            TelosSearchBar(value = "telos", onValueChange = {}, placeholder = "Search apps")
        }
    }

    @Test
    fun bannerAndSmallMessage_fontScale2_light() {
        capture(dark = false) {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Banner(
                        modifier = Modifier.fillMaxWidth(),
                        text = "Large text should wrap without clipping actions.",
                        icon = android.R.drawable.ic_dialog_info,
                        primaryAction = { TextButton(onClick = {}) { Text("OK") } },
                    )
                    SmallMessage(
                        modifier = Modifier.padding(top = 16.dp),
                        icon = android.R.drawable.ic_dialog_info,
                        text = "Sync completed",
                    )
                }
            }
        }
    }

    private fun capture(
        dark: Boolean,
        settleAnimations: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    content()
                }
            }
        }
        if (settleAnimations) {
            // TelosSearchBar's clear button enters with AnimatedVisibility;
            // advance past it so the baseline is not timing-dependent.
            composeRule.mainClock.advanceTimeBy(1_000)
        }
        composeRule.onRoot().captureRoboImage()
    }
}
