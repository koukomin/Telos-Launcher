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
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.desktopsync.DesktopLanPairClient
import org.junit.Assert.assertEquals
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

    @Test fun editedFieldsAreSubmittedAfterPastingUri() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var submitted: DesktopLanPairClient.PairPayload? = null
        val uri = DesktopLanPairClient.buildUri("ABCD2345", "192.168.1.5", 17890, tls = true)

        compose.setContent {
            MaterialTheme {
                DesktopPairingScreen(pair = { _, payload ->
                    submitted = payload
                    Result.success(DesktopLanPairClient.PairResult("synthetic", 0L, "bundle"))
                })
            }
        }
        fun edit(label: Int, value: String) {
            compose.onNodeWithText(context.getString(label)).performScrollTo().performTextReplacement(value)
        }
        edit(I18nR.string.desktop_lan_pair_qr_uri, uri)
        edit(I18nR.string.desktop_lan_pair_host, "192.168.1.10")
        edit(I18nR.string.desktop_lan_pair_port, "19000")
        edit(I18nR.string.desktop_lan_pair_code, "EFGH6789")
        compose.onNodeWithText(context.getString(I18nR.string.desktop_lan_pair_connect))
            .performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(DesktopLanPairClient.PairPayload("EFGH6789", "192.168.1.10", 19000, tls = true), submitted)
        }
    }

}
