package de.mm20.launcher2.ui.media.photos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.rememberVirtualAppBlur
import de.mm20.launcher2.base.R as BaseR
import org.junit.Rule
import org.junit.Test

class ViewerChromeLargeTextTest {
    @get:Rule val compose = createComposeRule()

    @Test fun allActionsRemainReachableAndFavoriteReportsItsState() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    Box(Modifier.requiredWidth(320.dp)) {
                        ViewerPillBar(rememberVirtualAppBlur()) {
                            ViewerAction(BaseR.drawable.share_24px, "Share") {}
                            ViewerAction(BaseR.drawable.favorite_24px, "Favorite", selected = true) {}
                            ViewerAction(BaseR.drawable.tune_24px, "Edit") {}
                            ViewerAction(BaseR.drawable.delete_24px, "Delete") {}
                            ViewerAction(BaseR.drawable.info_24px, "Details") {}
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Favorite").performScrollTo().assertIsOn()
        compose.onNodeWithText("Details").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Share").performScrollTo().assertIsDisplayed()
    }
}
