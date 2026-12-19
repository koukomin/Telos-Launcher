package de.mm20.launcher2.ui.launcher.search.filters
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.search.SearchFilters

@Composable
fun SearchFilters(
    filters: SearchFilters,
    onFiltersChange: (SearchFilters) -> Unit,
    modifier: Modifier = Modifier,
    settings: Boolean = false
) {
    val allCategoriesEnabled = filters.allCategoriesEnabled
    Column(
        modifier = modifier
            .padding(horizontal = 4.dp),
    ) {
        FilterChip(
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            selected = filters.allowNetwork,
            onClick = {
                onFiltersChange(filters.copy(allowNetwork = !filters.allowNetwork))
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(BaseR.drawable.language_20px),
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                )
            },
            label = { Text(stringResource(I18nR.string.search_filter_online)) }
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        Text(
            text = stringResource(I18nR.string.search_filter_quick_filters),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        FlowRow {
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.apps && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(apps = !filters.apps))
                    } else {
                        onFiltersChange(filters.toggleApps())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.apps_20px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.search_filter_apps)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.files && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(files = !filters.files))
                    } else {
                        onFiltersChange(filters.toggleFiles())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.description_20px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.preference_search_files)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.contacts && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(contacts = !filters.contacts))
                    } else {
                        onFiltersChange(filters.toggleContacts())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.person_20px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.preference_search_contacts)) }
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        FlowRow {
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.documents && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(documents = !filters.documents))
                    } else {
                        onFiltersChange(filters.toggleDocuments())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.article_24px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.file_type_document)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.images && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(images = !filters.images))
                    } else {
                        onFiltersChange(filters.toggleImages())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.photo_24px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.file_type_image)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.video && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(video = !filters.video))
                    } else {
                        onFiltersChange(filters.toggleVideo())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.movie_24px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.file_type_video)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.music && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(music = !filters.music))
                    } else {
                        onFiltersChange(filters.toggleMusic())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.music_note_24px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.file_type_music)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.events && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(events = !filters.events))
                    } else {
                        onFiltersChange(filters.toggleEvents())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.today_20px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.preference_search_calendar)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.reminders && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(reminders = !filters.reminders))
                    } else {
                        onFiltersChange(filters.toggleReminders())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.task_alt_24px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.widget_name_reminders)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.shortcuts && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(shortcuts = !filters.shortcuts))
                    } else {
                        onFiltersChange(filters.toggleShortcuts())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.mobile_arrow_up_right_20px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.preference_search_appshortcuts)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.articles && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(articles = !filters.articles))
                    } else {
                        onFiltersChange(filters.toggleArticles())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.wikipedia),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.preference_search_wikipedia)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.websites && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(websites = !filters.websites))
                    } else {
                        onFiltersChange(filters.toggleWebsites())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.public_20px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.preference_search_websites)) }
            )
            FilterChip(
                modifier = Modifier.padding(end = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.places && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(places = !filters.places))
                    } else {
                        onFiltersChange(filters.togglePlaces())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.location_on_20px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.preference_search_locations)) }
            )
            FilterChip(
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.tools && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(tools = !filters.tools))
                    } else {
                        onFiltersChange(filters.toggleTools())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.handyman_20px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.search_filter_tools)) }
            )
            FilterChip(
                modifier = Modifier.padding(start = 16.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                selected = filters.settings && (!allCategoriesEnabled || settings),
                onClick = {
                    if (settings) {
                        onFiltersChange(filters.copy(settings = !filters.settings))
                    } else {
                        onFiltersChange(filters.toggleSettings())
                    }
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(BaseR.drawable.settings_24px),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                },
                label = { Text(stringResource(I18nR.string.settings)) }
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        FilterChip(
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            selected = filters.hiddenItems,
            onClick = {
                onFiltersChange(filters.copy(hiddenItems = !filters.hiddenItems))
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(BaseR.drawable.visibility_off_20px),
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                )
            },
            label = { Text(stringResource(I18nR.string.preference_hidden_items)) }
        )
    }
}
