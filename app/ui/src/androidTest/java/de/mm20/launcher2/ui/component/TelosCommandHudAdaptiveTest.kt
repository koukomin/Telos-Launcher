package de.mm20.launcher2.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TelosCommandHudAdaptiveTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sharedPillAnnouncesItsSelectionAfterActivation() {
        val active = mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                TelosTechPill(text = "Updated apps", isSelected = active.value, onClick = { active.value = !active.value })
            }
        }

        compose.onNodeWithText("Updated apps").assertIsNotSelected().performClick().assertIsSelected()
    }

    @Test fun overflowingStoreActionsKeepTheirTouchTargetsAndCanStillBeInvoked() {
        var clicked = -1
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalTelosTechBorderEffect provides TelosTechBorderEffect.Off) {
                    Box(Modifier.width(240.dp)) {
                        TelosCommandHud(
                            actions = List(7) { index ->
                                TelosHudAction(
                                    id = index.toString(),
                                    icon = R.drawable.download_24px,
                                    label = "Store action ${index + 1}",
                                    badge = if (index == 6) "12" else null,
                                    onClick = { clicked = index },
                                )
                            },
                            fitWidth = true,
                        )
                    }
                }
            }
        }

        compose.onNodeWithContentDescription("Store action 1").assertWidthIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Store action 7")
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        compose.runOnIdle { assertEquals(6, clicked) }
    }
}
