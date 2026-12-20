package de.mm20.launcher2.ui.media.stremio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.comms.stremio.StreamItem
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StremioStreamRowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun unsupportedStreamIsDisabledAndPlayableStreamInvokesTheAction() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var opened = 0
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    Column(Modifier.requiredWidth(300.dp)) {
                        StremioStreamRow(StreamItem("Provider", name = "Unavailable source"), last = false) { opened += 10 }
                        StremioStreamRow(
                            StreamItem("Provider", name = "Playable source", url = "https://fixture.invalid/video.mp4"),
                            last = true,
                        ) { opened++ }
                    }
                }
            }
        }
        compose.onNodeWithText("Unavailable source").assertIsNotEnabled()
        compose.onNodeWithText(context.getString(I18nR.string.au22_stremio_unsupported)).assertIsDisplayed()
        compose.onNodeWithText("Playable source").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }
}
