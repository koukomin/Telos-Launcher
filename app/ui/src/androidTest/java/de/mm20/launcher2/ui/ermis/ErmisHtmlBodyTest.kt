package de.mm20.launcher2.ui.ermis

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ErmisHtmlBodyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun accessibleLinkActivationRequiresReviewAndExplicitConfirmation() {
        val opened = mutableListOf<String>()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Construct a cleartext fixture without initiating or embedding an actual request.
        val link = java.net.URI("http", "example.org", "/path", null, null).toASCIIString()
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) { opened += uri }
                }) {
                    ErmisHtmlBody(
                        """<p><a href="$link">Plain HTTP</a> <a href="file:///data">Forbidden</a></p>""",
                        "Plain HTTP",
                        Modifier.fillMaxSize(),
                    )
                }
            }
        }
        // performClick uses the Compose semantics action, also exposed to accessibility services.
        val links = context.getString(I18nR.string.ermis_html_links, 1)
        val title = context.getString(I18nR.string.ermis_html_link_title)
        compose.onNodeWithText(links).performClick()
        compose.onNodeWithText("Plain HTTP").performClick()
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(link).assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.ermis_html_link_http_warning)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<String>(), opened) }
        compose.onNodeWithText(context.getString(I18nR.string.ermis_html_link_cancel)).performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), opened) }
        compose.onNodeWithText(links).performClick()
        compose.onNodeWithText("Plain HTTP").performClick()
        compose.onNodeWithText(context.getString(I18nR.string.ermis_html_link_open)).performClick()
        compose.runOnIdle { assertEquals(listOf(link), opened) }
    }
}
