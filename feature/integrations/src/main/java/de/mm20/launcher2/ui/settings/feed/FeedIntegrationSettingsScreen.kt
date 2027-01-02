package de.mm20.launcher2.ui.settings.feed
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.component.LargeMessage
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import kotlinx.serialization.Serializable

@Serializable
data object FeedIntegrationSettingsRoute : NavKey

@Composable
fun FeedIntegrationSettingsScreen() {
    val context = LocalContext.current

    val viewModel: FeedIntegrationSettingsScreenVM = viewModel()
    val selectedProvider by viewModel.providerPackage.collectAsStateWithLifecycle(null)
    val feedEnabled by viewModel.feedEnabled.collectAsStateWithLifecycle(null)

    val providers = remember { viewModel.getFeedProviders(context) }
    PreferenceScreen(
        title = stringResource(I18nR.string.preference_feed_integration),
        helpUrl = "https://koukomin.github.io/Telos-Launcher/docs/user-guide/integrations/feed"
    ) {
        if (providers.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillParentMaxHeight()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    LargeMessage(
                        icon = BaseR.drawable.news_48px,
                        text = stringResource(I18nR.string.no_feed_providers),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        } else {
            item {
                PreferenceCategory {
                    SwitchPreference(
                        icon = BaseR.drawable.news_24px,
                        title = stringResource(I18nR.string.preference_feed_integration),
                        summary = stringResource(I18nR.string.preference_feed_enable_summary),
                        value = feedEnabled == true,
                        onValueChanged = {
                            viewModel.setFeedEnabled(it)
                        }
                    )
                }
            }
            item {
                PreferenceCategory(stringResource(I18nR.string.preference_category_feed_provider)) {
                    for (prov in providers) {
                        Preference(
                            title = prov.label,
                            icon = if (prov.packageName == selectedProvider) BaseR.drawable.radio_button_checked_24px else BaseR.drawable.radio_button_unchecked_24px,
                            onClick = {
                                viewModel.setProviderPackage(prov.packageName)
                            }
                        )
                    }
                }
            }
        }
    }
}