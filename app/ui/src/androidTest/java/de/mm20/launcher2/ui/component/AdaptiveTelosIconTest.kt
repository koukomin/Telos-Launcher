package de.mm20.launcher2.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.base.R
import de.mm20.launcher2.search.VirtualAppIcon
import org.junit.Rule
import org.junit.Test

class AdaptiveTelosIconTest {
    @get:Rule val compose = createComposeRule()

    @Test fun akouContactsAndStoreFollowTheSelectedShape() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cases = listOf(
            R.drawable.ic_app_akou_fg to 0xFF8E24AA.toInt(),
            R.drawable.ic_app_contacts_fg to 0xFF4527A0.toInt(),
            R.drawable.ic_app_store_fg to 0xFF1E69B8.toInt(),
        )
        val shape = mutableStateOf<Shape>(RectangleShape)
        val icon = mutableStateOf(VirtualAppIcon.adaptive(context, cases[0].first, cases[0].second))
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(80.dp).testTag("icon").background(Color.Magenta)) {
                    androidx.compose.runtime.key(icon.value) {
                        ShapedLauncherIcon(size = 80.dp, icon = { icon.value }, shape = shape.value)
                    }
                }
            }
        }
        fun matchesShape(circle: Boolean): Boolean {
            val bitmap = compose.onNodeWithTag("icon").captureToImage().asAndroidBitmap()
            // The adaptive plate is a gradient. Verify clipping against the test backdrop.
            val backdrop = android.graphics.Color.MAGENTA
            if (bitmap.getPixel(bitmap.width / 2, bitmap.height / 2) == backdrop) return false
            val x = bitmap.width / 10
            val y = bitmap.height / 10
            return listOf(x, bitmap.width - 1 - x).all { px ->
                listOf(y, bitmap.height - 1 - y).all { py ->
                    (bitmap.getPixel(px, py) == backdrop) == circle
                }
            }
        }
        for ((foreground, background) in cases) {
            compose.runOnIdle {
                shape.value = RectangleShape
                icon.value = VirtualAppIcon.adaptive(context, foreground, background)
            }
            compose.waitUntil(10_000) { matchesShape(circle = false) }
            compose.runOnIdle { shape.value = CircleShape }
            compose.waitUntil(10_000) { matchesShape(circle = true) }
        }
    }
}
