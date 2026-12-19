package de.mm20.launcher2.ui.settings.searchactions

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import de.mm20.launcher2.searchactions.builders.CustomizableSearchActionBuilder
import de.mm20.launcher2.ui.component.SearchActionIcon
import de.mm20.launcher2.ui.component.dragndrop.DraggableItem
import de.mm20.launcher2.ui.component.dragndrop.rememberLazyDragAndDropListState
import de.mm20.launcher2.ui.component.getSearchActionIconVector
import de.mm20.launcher2.ui.component.preferences.DragAndDropPreferenceScreen
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.preferences.groupedPreferenceShape
import de.mm20.launcher2.ui.ktx.animateShapeAsState
import de.mm20.launcher2.ui.settings.common.ReorderPreferenceHint
import kotlinx.serialization.Serializable

@Serializable
data object SearchActionsSettingsRoute : NavKey

@Composable
fun SearchActionsSettingsScreen() {
    val viewModel: SearchActionsSettingsScreenVM = viewModel()

    val listState = rememberLazyDragAndDropListState(
        onDragStart = {
            it.key != "divider" && !(it.key as String).startsWith("disabled-")
        },
        onItemMove = { from, to -> viewModel.moveItem(from.index - 1, to.index - 1) },
    )

    val searchActions by viewModel.searchActions.collectAsState()
    val disabledActions by viewModel.disabledActions.collectAsState()

    DragAndDropPreferenceScreen(
        title = {
            Text(
                stringResource(id = I18nR.string.preference_screen_search_actions),
                fontWeight = FontWeight.SemiBold,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
            )
        },
        helpUrl = "https://koukomin.github.io/Telos-Launcher/docs/user-guide/search/quickactions",
        lazyColumnState = listState,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "disabled-info") {
            ReorderPreferenceHint()
        }
        itemsIndexed(
            items = searchActions,
            key = { _, it -> it.key },
        ) { index, item ->
            DraggableItem(
                state = listState,
                key = item.key,
            ) { isDragging ->
                val shape = groupedPreferenceShape(index, searchActions.size)
                val draggedShape = MaterialTheme.shapes.medium
                val elevation by animateDpAsState(if (isDragging) 4.dp else 0.dp)
                Surface(
                    shadowElevation = elevation,
                    tonalElevation = elevation,
                    modifier = Modifier.zIndex(if (isDragging) 1f else 0f),
                    shape = animateShapeAsState(
                        if (isDragging) draggedShape else shape
                    ).value,
                ) {
                    if (item is CustomizableSearchActionBuilder) {
                        Preference(
                            icon = { SearchActionIcon(item) },
                            title = item.label,
                            onClick = { viewModel.editAction(item) },
                            controls = {
                                var showDropdown by remember { mutableStateOf(false) }
                                IconButton(onClick = { showDropdown = true }) {
                                    Icon(
                                        painterResource(BaseR.drawable.more_vert_24px),
                                        stringResource(I18nR.string.edit),
                                    )
                                    DropdownMenuPopup(
                                        expanded = showDropdown,
                                        onDismissRequest = { showDropdown = false },
                                    ) {
                                        DropdownMenuGroup(
                                            shapes = MenuDefaults.groupShapes(),
                                        ) {
                                            DropdownMenuItem(
                                                shape = MenuDefaults.leadingItemShape,
                                                leadingIcon = {
                                                    Icon(
                                                        painterResource(BaseR.drawable.edit_24px),
                                                        contentDescription = null,
                                                    )
                                                },
                                                text = { Text(stringResource(I18nR.string.edit)) },
                                                onClick = {
                                                    viewModel.editAction(item)
                                                    showDropdown = false
                                                },
                                            )
                                            DropdownMenuItem(
                                                shape = MenuDefaults.trailingItemShape,
                                                leadingIcon = {
                                                    Icon(
                                                        painterResource(BaseR.drawable.delete_24px),
                                                        contentDescription = null,
                                                    )
                                                },
                                                text = { Text(stringResource(I18nR.string.menu_delete)) },
                                                onClick = {
                                                    viewModel.removeAction(item)
                                                    showDropdown = false
                                                },
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    } else {
                        SwitchPreference(
                            icon = getSearchActionIconVector(item.icon),
                            title = item.label,
                            value = true,
                            onValueChanged = { viewModel.removeAction(item) },
                        )
                    }
                }
            }
        }
        item(key = "divider") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp),
            )
        }
        itemsIndexed(
            items = disabledActions,
            key = { _, it -> "disabled-${it.key}" },
        ) { index, item ->
            val shape = groupedPreferenceShape(index, disabledActions.size)
            Box(modifier = Modifier.clip(shape)) {
                SwitchPreference(
                    icon = getSearchActionIconVector(item.icon),
                    title = item.label,
                    value = false,
                    onValueChanged = { viewModel.addAction(item) },
                )
            }
        }
        item(key = "disabled-button") {
            FilledTonalButton(
                modifier = Modifier.padding(top = 10.dp),
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                onClick = { viewModel.createAction() },
            ) {
                Icon(
                    painterResource(BaseR.drawable.add_20px),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(end = ButtonDefaults.IconSpacing)
                        .size(ButtonDefaults.IconSize),
                )
                Text(stringResource(I18nR.string.create_search_action_title))
            }
        }
    }

    val editAction by viewModel.showEditDialogFor
    val createAction by viewModel.showCreateDialog

    EditSearchActionSheet(
        expanded = createAction,
        initialSearchAction = null,
        onSave = { viewModel.addAction(it) },
        onDismiss = { viewModel.dismissDialogs() },
    )
    EditSearchActionSheet(
        expanded = editAction != null,
        initialSearchAction = editAction,
        onSave = { viewModel.updateAction(editAction!!, it) },
        onDismiss = { viewModel.dismissDialogs() },
    )
}
