package de.mm20.launcher2.ui.sync

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Rule
import org.junit.Test

class SyncAdaptiveTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pairingActionsAreReachableInShortWindowWithEnlargedText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.size(width = 240.dp, height = 200.dp)) {
                        DesktopPairingScreen()
                    }
                }
            }
        }

        compose.onNodeWithText(context.getString(I18nR.string.shortcut_label_unavailable))
            .assertDoesNotExist()
        for (action in listOf(I18nR.string.desktop_lan_pair_connect, I18nR.string.desktop_lan_pair_fetch_bundle)) {
            compose.onNodeWithText(context.getString(action)).performScrollTo().assertIsDisplayed()
        }
    }
}
