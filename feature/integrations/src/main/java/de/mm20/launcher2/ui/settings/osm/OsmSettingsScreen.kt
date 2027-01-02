package de.mm20.launcher2.ui.settings.osm
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.preferences.search.LocationSearchSettings
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.preferences.TextPreference
import kotlinx.serialization.Serializable

@Serializable
data object OsmSettingsRoute: NavKey

@Composable
fun OsmSettingsScreen() {
    val viewModel: OsmSettingsScreenVM = viewModel()
    val osmLocations by viewModel.osmLocations.collectAsStateWithLifecycle()
    val hideUncategorized by viewModel.hideUncategorized.collectAsStateWithLifecycle()
    val customOverpassUrl by viewModel.customOverpassUrl.collectAsStateWithLifecycle()

    PreferenceScreen(title = stringResource(I18nR.string.preference_search_osm_locations)) {
        item {
            PreferenceCategory {
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_osm_locations),
                    summary = stringResource(I18nR.string.preference_search_osm_locations_summary),
                    value = osmLocations == true,
                    onValueChanged = {
                        viewModel.setOsmLocations(it)
                    },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_locations_hide_uncategorized),
                    summary = stringResource(I18nR.string.preference_search_locations_hide_uncategorized_summary),
                    value = hideUncategorized == true,
                    enabled = osmLocations == true,
                    onValueChanged = {
                        viewModel.setHideUncategorized(it)
                    }
                )
            }
        }

        item {
            PreferenceCategory(stringResource(I18nR.string.preference_category_advanced)) {
                TextPreference(
                    title = stringResource(I18nR.string.preference_search_location_custom_overpass_url),
                    value = customOverpassUrl ?: "",
                    placeholder = LocationSearchSettings.DefaultOverpassUrl,
                    summary = customOverpassUrl?.takeIf { it.isNotBlank() }
                        ?: LocationSearchSettings.DefaultOverpassUrl,
                    onValueChanged = {
                        viewModel.setCustomOverpassUrl(it)
                    },
                    enabled = osmLocations == true,
                )
            }
        }
    }
}