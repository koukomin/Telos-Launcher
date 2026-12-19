package de.mm20.launcher2.ui.component.view

import android.view.View
import android.widget.TextView
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class ComposeAndroidViewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun invisibleViewReservesSpaceWithoutRenderingText() {
        compose.setContent {
            val context = LocalContext.current
            val view = remember(context) {
                TextView(context).apply {
                    text = "Hidden label"
                    visibility = View.INVISIBLE
                }
            }
            ComposeAndroidView(view, Modifier.size(48.dp).testTag("slot"))
        }
        compose.onAllNodesWithText("Hidden label").assertCountEquals(0)
        compose.onNodeWithTag("slot").assertWidthIsEqualTo(48.dp)
    }
}
