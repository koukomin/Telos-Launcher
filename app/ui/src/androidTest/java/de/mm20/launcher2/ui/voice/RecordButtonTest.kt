package de.mm20.launcher2.ui.voice

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RecordButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactRecordButtonKeepsAnAccessibleTouchTarget() {
        var clicks = 0
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.au_capture_record)
        compose.setContent { MaterialTheme { RecordButton { clicks++ } } }
        val button = compose.onNodeWithContentDescription(label).assertHasClickAction()
        val bounds = button.getUnclippedBoundsInRoot()
        assertTrue(bounds.right - bounds.left >= 48.dp && bounds.bottom - bounds.top >= 48.dp)
        button.performClick()
        compose.runOnIdle { assertEquals(1, clicks) }
    }
}
