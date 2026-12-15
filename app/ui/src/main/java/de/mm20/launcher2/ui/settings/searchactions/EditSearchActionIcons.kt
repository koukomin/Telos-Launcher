package de.mm20.launcher2.ui.settings.searchactions

import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FlexibleBottomAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.searchactions.actions.SearchActionIcon
import de.mm20.launcher2.searchactions.builders.AppSearchActionBuilder
import de.mm20.launcher2.searchactions.builders.CustomIntentActionBuilder
import de.mm20.launcher2.searchactions.builders.CustomWebsearchActionBuilder
import de.mm20.launcher2.searchactions.builders.CustomizableSearchActionBuilder
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.BottomSheet
import de.mm20.launcher2.ui.component.ExperimentalBadge
import de.mm20.launcher2.ui.component.SearchActionIcon
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.ktx.toPixels

@Composable
fun PickIcon(viewModel: EditSearchActionSheetVM) {
    val action by viewModel.searchAction

    val iconSizePx = 20.dp.toPixels()

    val pickIconLauncher =
        rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) {
            if (it != null) viewModel.importIcon(it, iconSizePx.toInt())
        }

    AnimatedContent(
        action?.customIcon == null,
        modifier = Modifier
            .padding(16.dp)
            .navigationBarsPadding()
    ) {
        if (it) {

            val availableIcons =
                remember { SearchActionIcon.entries.filter { it != SearchActionIcon.Custom } }

            Column {
                LazyVerticalGrid(columns = GridCells.Adaptive(64.dp)) {
                    if (action is AppSearchActionBuilder) {
                        item {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val isSelected =
                                    action?.icon == SearchActionIcon.Custom && action?.customIcon == null
                                SearchActionIconTile(isSelected, onClick = {
                                    viewModel.setCustomIcon(null)
                                }) {
                                    SearchActionIcon(
                                        icon = SearchActionIcon.Custom,
                                        componentName = (action as AppSearchActionBuilder).baseIntent.component,
                                        size = 24.dp,
                                        color = 1,
                                    )
                                }
                            }
                        }
                    }
                    items(availableIcons) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val isSelected = action?.icon == it
                            SearchActionIconTile(isSelected, onClick = {
                                viewModel.setIcon(it)
                            }) {
                                SearchActionIcon(
                                    icon = it,
                                    size = 24.dp,
                                    color = 0,
                                )
                            }
                        }
                    }
                }
                TextButton(
                    modifier = Modifier.padding(vertical = 8.dp),
                    onClick = { pickIconLauncher.launch("image/*") }) {
                    Text(stringResource(I18nR.string.websearch_dialog_custom_icon))
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()

            ) {
                SearchActionIconTile {
                    SearchActionIcon(builder = action!!, size = 24.dp)
                }
                Row(
                    modifier = Modifier.padding(top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        modifier = Modifier.padding(end = 16.dp),
                        text = stringResource(I18nR.string.au3_searchset_icon_monochrome),
                        textAlign = TextAlign.End,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Switch(
                        checked = action?.iconColor == 0,
                        onCheckedChange = { viewModel.setIconColor(if (it) 0 else 1) })
                }
                Row(
                    modifier = Modifier
                        .padding(top = 24.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(
                        space = 16.dp,
                        alignment = Alignment.End
                    )
                ) {
                    OutlinedButton(
                        onClick = { pickIconLauncher.launch("image/*") }) {
                        Text(stringResource(I18nR.string.websearch_dialog_replace_icon))
                    }
                    OutlinedButton(
                        onClick = { viewModel.setIcon(SearchActionIcon.Search) },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(stringResource(I18nR.string.websearch_dialog_delete_icon))
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchActionIconTile(
    filled: Boolean = true,
    onClick: () -> Unit = {},
    icon: @Composable () -> Unit,
) {

    Box(
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .then(
                if (filled) Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                else Modifier.border(
                    1.dp,
                    MaterialTheme.colorScheme.outline,
                    MaterialTheme.shapes.medium
                )
            )
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.padding(16.dp)) {
            icon()
        }
    }
}

@Composable
internal fun IntentExtrasEditor(viewModel: EditSearchActionSheetVM) {

    val action = viewModel.searchAction.value
    val extras = remember(action?.key) {
        when (action) {
            is CustomIntentActionBuilder -> action.baseIntent.extras
            is AppSearchActionBuilder -> action.baseIntent.extras
            else -> null
        }

    }

    val keys = remember(extras) { extras?.keySet()?.sorted() ?: emptyList() }

    Column(
        modifier = Modifier.padding(top = 24.dp)
    ) {
        Text(stringResource(I18nR.string.au3_searchset_intent_extras), style = MaterialTheme.typography.titleSmall)
        for (key in keys) {
            Row(
                modifier = Modifier.padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val value = extras?.get(key)
                when (value) {
                    is String -> {
                        OutlinedTextField(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 8.dp),
                            value = value,
                            onValueChange = { viewModel.putStringExtra(key, it) },
                            label = { Text(key) },
                            leadingIcon = {
                                Text("ABC", style = MaterialTheme.typography.labelSmall)
                            },
                            singleLine = true,
                        )
                    }

                    is Long -> {
                        OutlinedTextField(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 8.dp),
                            value = value.toString(),
                            onValueChange = {
                                viewModel.putLongExtra(
                                    key,
                                    it.replace(Regex("[^0-9]"), "").toLongOrNull() ?: 0
                                )
                            },
                            label = { Text(key) },
                            leadingIcon = {
                                Text("1234", style = MaterialTheme.typography.labelSmall)
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                    }

                    is Int -> {
                        OutlinedTextField(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 8.dp),
                            value = value.toString(),
                            onValueChange = {
                                viewModel.putIntExtra(
                                    key,
                                    it.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0
                                )
                            },
                            label = { Text(key) },
                            leadingIcon = {
                                Text("123", style = MaterialTheme.typography.labelSmall)
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                    }

                    is Double -> {
                        OutlinedTextField(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 8.dp),
                            value = value.toString(),
                            onValueChange = {
                                viewModel.putDoubleExtra(
                                    key,
                                    it.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
                                )
                            },
                            label = { Text(key) },
                            leadingIcon = {
                                Text("1.00", style = MaterialTheme.typography.labelSmall)
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                    }

                    is Float -> {
                        OutlinedTextField(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 8.dp),
                            value = value.toString(),
                            onValueChange = {
                                viewModel.putFloatExtra(
                                    key,
                                    it.replace(Regex("[^0-9.]"), "").toFloatOrNull() ?: 0f
                                )
                            },
                            label = { Text(key) },
                            leadingIcon = {
                                Text("1.0", style = MaterialTheme.typography.labelSmall)
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                    }

                    is Boolean -> {
                        Switch(
                            checked = value,
                            onCheckedChange = { viewModel.putBooleanExtra(key, it) })
                        Text(
                            text = key,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                IconButton(
                    onClick = { viewModel.removeExtra(key) },
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        painterResource(BaseR.drawable.do_not_disturb_on_24px),
                        contentDescription = stringResource(I18nR.string.menu_delete)
                    )
                }
            }
        }


        OutlinedCard(
            modifier = Modifier
                .padding(top = 16.dp)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
        ) {

            var newKey by remember { mutableStateOf("") }
            var newType by remember { mutableStateOf("string") }
            var showTypeDropdown by remember { mutableStateOf(false) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                FilledTonalIconButton(
                    modifier = Modifier.padding(end = 8.dp),
                    onClick = { showTypeDropdown = !showTypeDropdown }
                ) {
                    when (newType) {
                        "bool" -> {
                            Icon(
                                painterResource(BaseR.drawable.toggle_on_24px),
                                contentDescription = null
                            )
                        }

                        "string" -> {
                            Text("ABC", style = MaterialTheme.typography.labelSmall)
                        }

                        "int" -> {
                            Text("123", style = MaterialTheme.typography.labelSmall)
                        }

                        "long" -> {
                            Text("1234", style = MaterialTheme.typography.labelSmall)
                        }

                        "float" -> {
                            Text("1.0", style = MaterialTheme.typography.labelSmall)
                        }

                        "double" -> {
                            Text("1.00", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    DropdownMenuPopup(
                        expanded = showTypeDropdown,
                        onDismissRequest = { showTypeDropdown = false }) {
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShapes()
                        ) {
                            DropdownMenuItem(
                                shape = MenuDefaults.leadingItemShape,
                                leadingIcon = {
                                    Text(
                                        "ABC",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                text = { Text(stringResource(I18nR.string.au3_searchset_type_string)) },
                                onClick = {
                                    newType = "string"
                                    showTypeDropdown = false
                                })
                            DropdownMenuItem(
                                shape = MenuDefaults.middleItemShape,
                                leadingIcon = {
                                    Text(
                                        "123",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                text = { Text(stringResource(I18nR.string.au3_searchset_type_integer)) },
                                onClick = {
                                    newType = "int"
                                    showTypeDropdown = false
                                })
                            DropdownMenuItem(
                                shape = MenuDefaults.middleItemShape,
                                leadingIcon = {
                                    Text(
                                        "1234",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                text = { Text(stringResource(I18nR.string.au3_searchset_type_long)) },
                                onClick = {
                                    newType = "long"
                                    showTypeDropdown = false
                                })
                            DropdownMenuItem(
                                shape = MenuDefaults.middleItemShape,
                                leadingIcon = {
                                    Text(
                                        "1.0",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                text = { Text(stringResource(I18nR.string.au3_searchset_type_float)) },
                                onClick = {
                                    newType = "float"
                                    showTypeDropdown = false
                                })
                            DropdownMenuItem(
                                shape = MenuDefaults.middleItemShape,
                                leadingIcon = {
                                    Text(
                                        "1.00",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                text = { Text(stringResource(I18nR.string.au3_searchset_type_double)) },
                                onClick = {
                                    newType = "double"
                                    showTypeDropdown = false
                                })
                            DropdownMenuItem(
                                shape = MenuDefaults.trailingItemShape,
                                leadingIcon = {
                                    Icon(
                                        painterResource(BaseR.drawable.toggle_on_24px),
                                        null
                                    )
                                },
                                text = { Text(stringResource(I18nR.string.au3_searchset_type_boolean)) },
                                onClick = {
                                    newType = "bool"
                                    showTypeDropdown = false
                                })
                        }
                    }
                }
                OutlinedTextField(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 8.dp),
                    label = { Text(stringResource(I18nR.string.au3_searchset_intent_key)) },
                    value = newKey,
                    onValueChange = { newKey = it },
                    singleLine = true,
                )
                FilledIconButton(
                    modifier = Modifier.padding(start = 8.dp),
                    onClick = {
                        when (newType) {
                            "string" -> viewModel.putStringExtra(newKey)
                            "int" -> viewModel.putIntExtra(newKey)
                            "bool" -> viewModel.putBooleanExtra(newKey)
                            "long" -> viewModel.putLongExtra(newKey)
                            "double" -> viewModel.putDoubleExtra(newKey)
                            "float" -> viewModel.putFloatExtra(newKey)
                        }
                        newKey = ""
                    },
                    enabled = newKey.isNotBlank()
                ) {
                    Icon(painterResource(BaseR.drawable.add_24px), contentDescription = null)
                }
            }
        }
    }
}
