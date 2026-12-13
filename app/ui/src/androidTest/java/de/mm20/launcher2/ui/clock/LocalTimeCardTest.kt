package de.mm20.launcher2.ui.clock

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LocalTimeCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun localTimeUsesTheCurrentLightAndDarkSurface() {
        val light = lightColorScheme()
        val dark = darkColorScheme()
        val scheme = mutableStateOf(light)
        compose.setContent {
            MaterialTheme(colorScheme = scheme.value) {
                Box(Modifier.width(300.dp).testTag("clock")) {
                    LocalTimeCard("Local time", "12:34:56", "Monday")
                }
            }
        }
        compose.onNodeWithText("12:34:56").assertExists()
        fun background(): Int {
            val bitmap = compose.onNodeWithTag("clock").captureToImage().asAndroidBitmap()
            return bitmap.getPixel(bitmap.width / 2, bitmap.height - bitmap.height / 12)
        }
        assertEquals(light.surfaceContainerLow.toArgb(), background())
        compose.runOnIdle { scheme.value = dark }
        assertEquals(dark.surfaceContainerLow.toArgb(), background())
    }
}
