package de.mm20.launcher2.ui.settings.filterbar

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.KeyboardFilterBarItem
import de.mm20.launcher2.ui.component.dragndrop.DraggableItem
import de.mm20.launcher2.ui.component.dragndrop.rememberLazyDragAndDropListState
import de.mm20.launcher2.ui.component.preferences.DragAndDropPreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.launcher.search.filters.getLabel
import de.mm20.launcher2.ui.launcher.search.filters.iconMedium
import de.mm20.launcher2.ui.launcher.search.filters.isCategory
import kotlinx.serialization.Serializable

@Serializable
data object FilterBarSettingsRoute : NavKey

@Composable
fun FilterBarSettingsScreen() {
    val viewModel: FilterBarSettingsScreenVM = viewModel()
    val context = LocalContext.current
    val enabledItems by viewModel.filterBarItems.collectAsState()

    val listState = rememberLazyDragAndDropListState(
        onDragStart = {
            // Only enabled items can be reordered; disabled ones are just toggles
            val key = it.key
            key is KeyboardFilterBarItem && enabledItems?.contains(key) == true
        },
        onItemMove = { from, to ->
            val item = (from.key as? KeyboardFilterBarItem) ?: return@rememberLazyDragAndDropListState
            val toItem = (to.key as? KeyboardFilterBarItem) ?: return@rememberLazyDragAndDropListState
            viewModel.moveItem(item, toItem)
        },
    )

    val disabledItems by remember {
        derivedStateOf {
            KeyboardFilterBarItem.entries.filter { enabledItems?.contains(it) == false }
        }
    }

    DragAndDropPreferenceScreen(
        title = {
            Text(
                stringResource(id = I18nR.string.preference_customize_filter_bar),
                fontWeight = FontWeight.SemiBold,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
            )
        },
        lazyColumnState = listState,
    ) {
        val currentEnabled = enabledItems ?: return@DragAndDropPreferenceScreen

        item(key = "disabled-info") {
            Row(
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(BaseR.drawable.info_20px),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .size(16.dp),
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(I18nR.string.hint_drag_and_drop_reorder),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        // distinct(): a duplicated stored entry would otherwise crash the list (duplicate keys)
        val orderedItems = currentEnabled.distinct() + disabledItems
        for (i in orderedItems.indices) {
            val item = orderedItems[i]
            val prevItem = orderedItems.getOrNull(i - 1)
            if (prevItem != null && prevItem.isCategory != item.isCategory) {
                item(key = "divider-$i") {
                    HorizontalDivider()
                }
            }
            item(key = item) {
                DraggableItem(state = listState, key = item) { isDragging ->
                    val elevation by animateDpAsState(if (isDragging) 4.dp else 0.dp)
                    Surface(
                        shadowElevation = elevation,
                        tonalElevation = elevation,
                        modifier = Modifier.zIndex(if (isDragging) 1f else 0f),
                    ) {
                        SwitchPreference(
                            title = item.getLabel(context),
                            icon = item.iconMedium,
                            value = currentEnabled.contains(item),
                            onValueChanged = { checked ->
                                if (checked) {
                                    viewModel.addAction(item)
                                } else {
                                    viewModel.removeAction(item)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
