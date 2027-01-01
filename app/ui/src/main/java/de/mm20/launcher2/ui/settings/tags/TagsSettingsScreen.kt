package de.mm20.launcher2.ui.settings.tags
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.launcher.sheets.EditTagSheet
import kotlinx.serialization.Serializable

@Serializable
data object TagsSettingsRoute : NavKey

@Composable
fun TagsSettingsScreen() {
    val viewModel: TagsSettingsScreenVM = viewModel()

    val tags by remember { viewModel.tags }.collectAsState(emptyList())
    var tagToDelete by rememberSaveable { mutableStateOf<String?>(null) }

    PreferenceScreen(
        title = stringResource(I18nR.string.preference_screen_tags),
        helpUrl = "https://koukomin.github.io/Telos-Launcher/docs/user-guide/concepts/tags"
    ) {
        if (tags.isEmpty()) {
            item {
                Text(
                    text = stringResource(I18nR.string.all2_tags_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                )
            }
        }
        item {
            PreferenceCategory {
                for (tag in tags) {
                    var showMenu by remember(tag) { mutableStateOf(false) }

                    val icon by remember(tag) { viewModel.getIcon(tag) }.collectAsState(null)

                    Preference(
                        icon = {
                            ShapedLauncherIcon(
                                size = 36.dp,
                                icon = { icon },
                            )
                        },
                        title = { Text(tag) },
                        onClick = {
                            viewModel.editTag.value = tag
                        },
                        controls = {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(
                                    painterResource(BaseR.drawable.more_vert_24px),
                                    stringResource(I18nR.string.au3_searchset_more_options)
                                )
                            }
                            DropdownMenuPopup(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false }) {
                                DropdownMenuGroup(
                                    shapes = MenuDefaults.groupShapes()
                                ) {
                                    DropdownMenuItem(
                                        shape = MenuDefaults.leadingItemShape,
                                        text = { Text(stringResource(I18nR.string.duplicate)) },
                                        leadingIcon = {
                                            Icon(
                                                painterResource(BaseR.drawable.content_copy_24px),
                                                null
                                            )
                                        },
                                        onClick = {
                                            viewModel.duplicateTag(tag)
                                            showMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        shape = MenuDefaults.trailingItemShape,
                                        text = { Text(stringResource(I18nR.string.menu_delete)) },
                                        leadingIcon = {
                                            Icon(
                                                painterResource(BaseR.drawable.delete_24px),
                                                null
                                            )
                                        },
                                        onClick = {
                                            tagToDelete = tag
                                            showMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }
        item {
            androidx.compose.foundation.layout.Row(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    onClick = {
                        viewModel.createTag.value = true
                    }) {
                    Icon(
                        painterResource(BaseR.drawable.add_20px),
                        null,
                        modifier = Modifier
                            .padding(end = ButtonDefaults.IconSpacing)
                            .size(ButtonDefaults.IconSize)
                    )
                    Text(stringResource(I18nR.string.create_tag_title))
                }
                val autoCategorizing by viewModel.autoCategorizing
                val context = androidx.compose.ui.platform.LocalContext.current
                FilledTonalButton(
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    enabled = !autoCategorizing,
                    onClick = {
                        viewModel.autoCategorizeApps(context)
                    }) {
                    if (autoCategorizing) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = ButtonDefaults.IconSpacing)
                                .size(ButtonDefaults.IconSize),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            painterResource(BaseR.drawable.auto_awesome_24dp),
                            null,
                            modifier = Modifier
                                .padding(end = ButtonDefaults.IconSpacing)
                                .size(ButtonDefaults.IconSize)
                        )
                    }
                    Text(
                        stringResource(
                            if (autoCategorizing) I18nR.string.all2_tags_auto_categorizing
                            else I18nR.string.tags_auto_categorize
                        )
                    )
                }
            }
        }
        item {
            Text(
                text = stringResource(I18nR.string.tags_auto_categorize_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
    tagToDelete?.let { deleting ->
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { tagToDelete = null },
            text = { Text(stringResource(I18nR.string.au3_searchset_tag_delete_confirm, deleting)) },
            dismissButton = {
                TextButton(onClick = { tagToDelete = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteTag(deleting)
                        tagToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(I18nR.string.menu_delete))
                }
            },
        )
    }
    EditTagSheet(
        expanded = viewModel.editTag.value != null,
        tag = viewModel.editTag.value,
        onDismiss = {
            viewModel.editTag.value = null
            viewModel.createTag.value = false
        }
    )
    EditTagSheet(
        expanded = viewModel.createTag.value,
        tag = null,
        onDismiss = {
            viewModel.createTag.value = false
            viewModel.editTag.value = null
        }
    )
}
