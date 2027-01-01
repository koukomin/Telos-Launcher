package de.mm20.launcher2.ui.settings.hiddenitems
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.search.CalendarEvent
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.searchable.VisibilityLevel
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import kotlinx.serialization.Serializable

@Serializable
data object HiddenItemsSettingsRoute: NavKey

@Composable
fun HiddenItemsSettingsScreen() {
    val viewModel: HiddenItemsSettingsScreenVM = viewModel()

    val density = LocalDensity.current

    val shortcuts by viewModel.shortcuts.collectAsState()
    val apps by viewModel.allApps.collectAsState()
    val other by viewModel.hiddenItems.collectAsState()

    val showButton by viewModel.hiddenItemsButton.collectAsState()

    PreferenceScreen(
        title = stringResource(I18nR.string.preference_hidden_items),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            PreferenceCategory {
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_hidden_items_reveal_button),
                    summary = stringResource(I18nR.string.preference_hidden_items_reveal_button_summary),
                    value = showButton,
                    onValueChanged = { viewModel.setHiddenItemsButton(it) }
                )
            }
        }
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            )
        }
        if (shortcuts.isNotEmpty()) {
            item {
                Text(stringResource(I18nR.string.preference_screen_web_app_shortcuts),
                    modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleSmall)
            }
            hiddenItemRows(shortcuts, viewModel, density)
            item { Box(Modifier.height(8.dp)) }
        }
        if (shortcuts.isEmpty() && apps.isEmpty() && other.isEmpty()) {
            item {
                Text(
                    text = stringResource(I18nR.string.all2_hidden_items_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                )
            }
        }
        hiddenItemRows(apps, viewModel, density)

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            )
        }

        hiddenItemRows(other, viewModel, density)
    }
}

private fun LazyListScope.hiddenItemRows(
    items: List<SavableSearchable>,
    viewModel: HiddenItemsSettingsScreenVM,
    density: Density,
) {
    itemsIndexed(items, key = { _, it -> it.key }) { i, searchable ->
        val icon by remember(searchable.key) {
            viewModel.getIcon(searchable, with(density) { 32.dp.roundToPx() })
        }.collectAsState(null)

        val visibility by remember(searchable.key) {
            viewModel.getVisibility(searchable)
        }.collectAsState(null)

        var showDropdown by remember(searchable.key) { mutableStateOf(false) }
        val visibilityLabel = stringResource(
            when (visibility) {
                VisibilityLevel.Hidden -> I18nR.string.item_visibility_hidden
                VisibilityLevel.SearchOnly -> I18nR.string.item_visibility_search_only
                else -> I18nR.string.item_visibility_app_default
            }
        )

        val xs = MaterialTheme.shapes.extraSmall
        val md = MaterialTheme.shapes.medium

        Box(
            modifier = Modifier
                .clip(
                    xs.copy(
                        topStart = if (i == 0) md.topStart else xs.topStart,
                        topEnd = if (i == 0) md.topEnd else xs.topEnd,
                        bottomStart = if (i == items.lastIndex) md.bottomStart else xs.bottomStart,
                        bottomEnd = if (i == items.lastIndex) md.bottomEnd else xs.bottomEnd
                    )
                )
                .background(MaterialTheme.colorScheme.surface)
        ) {
            HiddenItem(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { stateDescription = visibilityLabel }
                    .clickable(role = Role.Button) {
                        if (searchable is Application || searchable is WebAppShortcut || searchable is CalendarEvent) {
                            showDropdown = true
                        } else {
                            if (visibility == null) return@clickable
                            viewModel.setVisibility(
                                searchable,
                                if (visibility == VisibilityLevel.Default) VisibilityLevel.Hidden else VisibilityLevel.Default
                            )
                        }
                    },
                icon = icon,
                label = searchable.label,
                visibility = visibility,
                visibilityLabel = visibilityLabel,
            )
            VisibilityDropdown(
                expanded = showDropdown,
                onDismissRequest = { showDropdown = false },
                item = searchable,
                value = visibility,
                onValueChanged = {
                    viewModel.setVisibility(searchable, it)
                    showDropdown = false
                }
            )
        }
    }
}

@Composable
private fun VisibilityDropdown(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    item: SavableSearchable,
    value: VisibilityLevel?,
    onValueChanged: (VisibilityLevel) -> Unit,
) {
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
    ) {
        DropdownMenuGroup(
            shapes = MenuDefaults.groupShapes(),
        ) {
            Text(
                text = stringResource(I18nR.string.customize_item_visibility),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val count = if (item is Application || item is WebAppShortcut || item is CalendarEvent) 3 else 2

            SelectableDropdownMenuItem(
                selected = value == VisibilityLevel.Default,
                shapes = MenuDefaults.itemShape(0, count),
                leadingIcon = {
                    Icon(
                        painterResource(BaseR.drawable.visibility_24px_filled),
                        contentDescription = null
                    )
                },
                selectedLeadingIcon = {
                    Icon(
                        painterResource(BaseR.drawable.check_24px),
                        contentDescription = null
                    )
                },
                text = {
                    Text(
                        when (item) {
                            is Application, is WebAppShortcut -> stringResource(I18nR.string.item_visibility_app_default)
                            is CalendarEvent -> stringResource(I18nR.string.item_visibility_calendar_default)
                            else -> stringResource(I18nR.string.item_visibility_search_only)
                        }
                    )
                },
                onClick = {
                    onValueChanged(VisibilityLevel.Default)
                },
            )
            if (item is Application || item is WebAppShortcut || item is CalendarEvent) {
                SelectableDropdownMenuItem(
                    selected = value == VisibilityLevel.SearchOnly,
                    shapes = MenuDefaults.itemShape(1, count),
                    leadingIcon = {
                        Icon(
                            painterResource(BaseR.drawable.visibility_24px),
                            contentDescription = null
                        )
                    },
                    selectedLeadingIcon = {
                        Icon(
                            painterResource(BaseR.drawable.check_24px),
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(stringResource(I18nR.string.item_visibility_search_only))
                    },
                    onClick = {
                        onValueChanged(VisibilityLevel.SearchOnly)
                    },
                )
            }
            SelectableDropdownMenuItem(
                selected = value == VisibilityLevel.Hidden,
                shapes = MenuDefaults.itemShape(count - 1, count),
                leadingIcon = {
                    Icon(
                        painterResource(BaseR.drawable.visibility_off_24px),
                        contentDescription = null
                    )
                },
                selectedLeadingIcon = {
                    Icon(
                        painterResource(BaseR.drawable.check_24px),
                        contentDescription = null
                    )
                },
                text = {
                    Text(stringResource(I18nR.string.item_visibility_hidden))
                },
                onClick = {
                    onValueChanged(VisibilityLevel.Hidden)
                },
            )
        }
    }
}

@Composable
private fun HiddenItem(
    modifier: Modifier,
    icon: LauncherIcon?,
    label: String,
    visibility: VisibilityLevel?,
    visibilityLabel: String,
) {
    Row(
        modifier = modifier
            .padding(vertical = 12.dp, horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShapedLauncherIcon(
            size = 32.dp,
            icon = { icon },
            modifier = Modifier.padding(end = 20.dp)
        )
        Text(
            label,
            modifier = Modifier.weight(1f, fill = true),
            style = MaterialTheme.typography.titleMedium
        )
        if (visibility != null) {
            Icon(
                modifier = Modifier.alpha(if (visibility == VisibilityLevel.Hidden) 0.55f else 1f),
                painter = painterResource(
                    when (visibility) {
                    VisibilityLevel.Hidden -> BaseR.drawable.visibility_off_24px
                    VisibilityLevel.Default -> BaseR.drawable.visibility_24px_filled
                    VisibilityLevel.SearchOnly -> BaseR.drawable.visibility_24px
                }),
                tint = if (visibility == VisibilityLevel.Default) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                contentDescription = visibilityLabel
            )
        }
    }
}