package de.mm20.launcher2.ui.launcher.sheets
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.mm20.launcher2.calendar.CalendarRepository
import de.mm20.launcher2.crashreporter.CrashReporter
import de.mm20.launcher2.data.customattrs.CustomAttributesRepository
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.plugin.PluginRepository
import de.mm20.launcher2.plugin.PluginType
import de.mm20.launcher2.search.Tag
import de.mm20.launcher2.search.calendar.CalendarListType
import de.mm20.launcher2.themes.colors.atTone
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.base.LocalAppWidgetHost
import de.mm20.launcher2.ui.component.DismissableBottomSheet
import de.mm20.launcher2.ui.component.DragResizeHandle
import de.mm20.launcher2.ui.component.LargeMessage
import de.mm20.launcher2.ui.component.MissingPermissionBanner
import de.mm20.launcher2.ui.component.dragndrop.DraggableItem
import de.mm20.launcher2.ui.component.dragndrop.LazyDragAndDropColumn
import de.mm20.launcher2.ui.component.dragndrop.rememberLazyDragAndDropListState
import de.mm20.launcher2.ui.component.preferences.CheckboxPreference
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.SliderPreference
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.ktx.toDp
import de.mm20.launcher2.ui.launcher.widgets.external.AppWidgetHost
import de.mm20.launcher2.ui.locals.LocalDarkTheme
import de.mm20.launcher2.ui.locals.LocalPreferDarkContentOverWallpaper
import de.mm20.launcher2.ui.settings.SettingsActivity
import de.mm20.launcher2.widgets.AppWidget
import de.mm20.launcher2.widgets.AppsWidget
import de.mm20.launcher2.widgets.AtAGlanceWidget
import de.mm20.launcher2.widgets.BatteryWidget
import de.mm20.launcher2.widgets.CalendarWidget
import de.mm20.launcher2.widgets.FreezeWidget
import de.mm20.launcher2.widgets.MusicWidget

import de.mm20.launcher2.widgets.NotesWidget
import de.mm20.launcher2.widgets.RemindersWidget
import de.mm20.launcher2.widgets.SystemWidget
import de.mm20.launcher2.widgets.WeatherWidget
import de.mm20.launcher2.widgets.Widget
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import java.text.Collator
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun ColumnScope.ConfigureWeatherWidget(
    widget: WeatherWidget,
    onWidgetUpdated: (WeatherWidget) -> Unit,
) {
    val context = LocalContext.current

    OutlinedCard {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            SwitchPreference(
                title = stringResource(I18nR.string.widget_config_weather_compact),
                iconPadding = false,
                value = !widget.config.showForecast,
                onValueChanged = {
                    onWidgetUpdated(widget.copy(config = widget.config.copy(showForecast = !it)))
                }
            )
            SwitchPreference(
                title = stringResource(I18nR.string.weather_dashboard_radar),
                iconPadding = false,
                value = widget.config.showRadarShortcut,
                onValueChanged = {
                    onWidgetUpdated(widget.copy(config = widget.config.copy(showRadarShortcut = it)))
                },
            )
            if (widget.config.showForecast) {
                SwitchPreference(
                    title = stringResource(I18nR.string.weather_dashboard_probability),
                    iconPadding = false,
                    value = widget.config.showPrecipitationChart,
                    onValueChanged = {
                        onWidgetUpdated(widget.copy(config = widget.config.copy(showPrecipitationChart = it)))
                    },
                )
            }
        }
    }
    TextButton(
        modifier = Modifier
            .padding(top = 8.dp)
            .align(Alignment.End),
        contentPadding = PaddingValues(
            end = 16.dp,
            top = 8.dp,
            start = 24.dp,
            bottom = 8.dp,
        ),
        onClick = {
            context.startActivity(
                Intent(
                    context,
                    SettingsActivity::class.java
                ).apply {
                    putExtra(
                        SettingsActivity.EXTRA_ROUTE,
                        SettingsActivity.ROUTE_WEATHER_INTEGRATION
                    )
                })
        }) {
        Text(stringResource(I18nR.string.widget_config_weather_integration_settings))
        Icon(
            modifier = Modifier
                .padding(start = ButtonDefaults.IconSpacing)
                .requiredSize(ButtonDefaults.IconSize),
            painter = painterResource(BaseR.drawable.open_in_new_20px), contentDescription = null
        )
    }
}

@Composable
fun ColumnScope.ConfigureFavoritesWidget(
    widget: AppsWidget,
    onWidgetUpdated: (AppsWidget) -> Unit,
) {
    val customAttrRepository = koinInject<CustomAttributesRepository>()

    val allTags by remember {
        customAttrRepository
            .getAllTags()
            .map {
                val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
                it
                    .sortedWith { el1, el2 ->
                        collator.compare(el1, el2)
                    }
            }
    }.collectAsState(emptyList())

    val tagsListState = rememberLazyListState()

    val bottomSheetManager = LocalBottomSheetManager.current

    var createTag by remember { mutableStateOf(false) }


    Row(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        ToggleButton(
            modifier = Modifier.weight(1f),
            checked = !widget.config.customTags,
            onCheckedChange = {
                if (it) {
                    onWidgetUpdated(widget.copy(config = widget.config.copy(customTags = false)))
                }
            },
            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
        ) {
            Icon(
                painterResource(
                    if (!widget.config.customTags) BaseR.drawable.check_20px else BaseR.drawable.star_20px
                ),
                contentDescription = null,
                modifier = Modifier
                    .padding(end = ToggleButtonDefaults.IconSpacing)
                    .size(ToggleButtonDefaults.IconSize)
            )

            Text(stringResource(I18nR.string.favorites))
        }
        ToggleButton(
            modifier = Modifier.weight(1f),
            checked = widget.config.customTags,
            onCheckedChange = {
                if (it) {
                    onWidgetUpdated(
                        widget.copy(
                            config = widget.config.copy(customTags = true)
                        )
                    )
                }
            },
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
        ) {
            Icon(
                painterResource(
                    if (widget.config.customTags) BaseR.drawable.check_20px else BaseR.drawable.tag_20px
                ),
                contentDescription = null,
                modifier = Modifier
                    .padding(end = ToggleButtonDefaults.IconSpacing)
                    .size(ToggleButtonDefaults.IconSize)
            )

            Text(stringResource(I18nR.string.preference_screen_tags))
        }
    }

    AnimatedContent(widget.config.customTags) { showTags ->
        Column(
            modifier = Modifier
                .fillMaxWidth(),
        ) {
            if (showTags) {
                var tagList by remember {
                    mutableStateOf(widget.config.tagList.toImmutableList())
                }


                val availableTags by remember {
                    derivedStateOf { allTags - tagList }
                }

                LaunchedEffect(tagList) {
                    onWidgetUpdated(
                        widget.copy(
                            config = widget.config.copy(
                                tagList = tagList
                            )
                        )
                    )
                }

                OutlinedCard(
                    modifier = Modifier.padding(top = 16.dp)
                ) {

                    val rowState = rememberLazyDragAndDropListState(
                        listState = tagsListState,
                        onItemMove = { from, to ->
                            val newTagList = tagList.toMutableList()
                            val tag = newTagList.removeAt(from.index)
                            newTagList.add(to.index, tag)
                            tagList = newTagList.toImmutableList()
                        },
                    )

                    LazyDragAndDropColumn(
                        state = rowState,
                        modifier = Modifier
                            .heightIn(max = 9999.dp)
                            .fillMaxWidth()
                            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                        bidirectionalDrag = false,
                    ) {
                        items(
                            tagList,
                            key = { it }
                        ) { tag ->
                            DraggableItem(state = rowState, key = tag) {
                                val elevation by animateDpAsState(if (it) 4.dp else 0.dp)
                                Surface(
                                    shadowElevation = elevation,
                                    tonalElevation = elevation,
                                    modifier = Modifier.zIndex(if (it) 1f else 0f)
                                ) {
                                    Preference(
                                        title = tag,
                                        icon = BaseR.drawable.tag_24px,
                                        controls = {
                                            IconButton(
                                                modifier = Modifier.offset(x = 8.dp),
                                                onClick = {
                                                    tagList = (tagList - tag).toImmutableList()
                                                }
                                            ) {
                                                Icon(
                                                    painterResource(BaseR.drawable.close_24px),
                                                    stringResource(I18nR.string.menu_remove),
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }


                var showAddMenu by remember { mutableStateOf(false) }

                Box {
                    FilledTonalButton(
                        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                        onClick = {
                            showAddMenu = true
                        },
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                        shapes = ButtonDefaults.shapes()
                    ) {
                        Icon(
                            painterResource(BaseR.drawable.add_20px),
                            null,
                            modifier = Modifier
                                .padding(end = ButtonDefaults.IconSpacing)
                                .size(ButtonDefaults.IconSize)
                        )
                        Text(stringResource(I18nR.string.select_tag))
                    }
                    DropdownMenuPopup(
                        expanded = showAddMenu,
                        onDismissRequest = { showAddMenu = false }) {
                        if (availableTags.isNotEmpty()) {
                            DropdownMenuGroup(
                                shapes = MenuDefaults.groupShape(0, 2),
                            ) {
                                for ((i, tag) in availableTags.withIndex()) {
                                    DropdownMenuItem(
                                        shape = if (availableTags.size == 1) MenuDefaults.standaloneItemShape
                                        else when (i) {
                                            0 -> MenuDefaults.leadingItemShape
                                            availableTags.lastIndex -> MenuDefaults.trailingItemShape
                                            else -> MenuDefaults.middleItemShape
                                        },
                                        leadingIcon = {
                                            Icon(
                                                painterResource(BaseR.drawable.tag_24px),
                                                null
                                            )
                                        },
                                        text = { Text(tag) },
                                        onClick = {
                                            tagList = (tagList + tag).toImmutableList()
                                            showAddMenu = false
                                        })
                                }
                            }
                            Spacer(
                                modifier = Modifier.height(MenuDefaults.GroupSpacing)
                            )
                        }
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShape(
                                if (availableTags.isEmpty()) 0 else 1,
                                if (availableTags.isEmpty()) 1 else 2,
                            )
                        ) {
                            DropdownMenuItem(
                                shape = MenuDefaults.standaloneItemShape,
                                leadingIcon = {
                                    Icon(painterResource(BaseR.drawable.add_24px), null)
                                },
                                text = {
                                    Text(
                                        stringResource(I18nR.string.edit_favorites_dialog_new_tag),
                                    )
                                },
                                onClick = {
                                    createTag = true
                                    showAddMenu = false
                                }
                            )
                        }
                    }
                }


                EditTagSheet(
                    expanded = createTag,
                    tag = null,
                    onTagSaved = { tag ->
                        val newTag = Tag(tag)
                        tagList = (tagList + newTag.tag).toImmutableList()
                    },
                    onDismiss = {
                        createTag = false
                    }
                )

                OutlinedCard(
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SwitchPreference(
                            title = stringResource(I18nR.string.preference_compact_tags),
                            iconPadding = false,
                            value = widget.config.compactTags,
                            onValueChanged = {
                                onWidgetUpdated(
                                    widget.copy(
                                        config = widget.config.copy(
                                            compactTags = it
                                        )
                                    )
                                )
                            },
                            enabled = widget.config.tagList.size > 1,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedCard(
                        modifier = Modifier.padding(top = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {

                            SwitchPreference(
                                title = stringResource(I18nR.string.preference_edit_button),
                                iconPadding = false,
                                value = widget.config.editButton,
                                onValueChanged = {
                                    onWidgetUpdated(
                                        widget.copy(
                                            config = widget.config.copy(
                                                editButton = it
                                            )
                                        )
                                    )
                                }
                            )
                            SwitchPreference(
                                title = stringResource(I18nR.string.preference_compact_tags),
                                iconPadding = false,
                                value = widget.config.compactTags,
                                onValueChanged = {
                                    onWidgetUpdated(
                                        widget.copy(
                                            config = widget.config.copy(
                                                compactTags = it
                                            )
                                        )
                                    )
                                }
                            )
                        }
                    }

                    OutlinedCard(
                        modifier = Modifier.padding(top = 16.dp)
                    ) {
                        SliderPreference(
                            title = stringResource(I18nR.string.favorites_skip_rows),
                            value = widget.config.skipRows,
                            min = 0,
                            max = 8,
                            onValueChanged = {
                                onWidgetUpdated(
                                    widget.copy(
                                        config = widget.config.copy(
                                            skipRows = it
                                        )
                                    )
                                )
                            }
                        )
                    }

                    TextButton(
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .align(Alignment.End),
                        contentPadding = PaddingValues(
                            end = 16.dp,
                            top = 8.dp,
                            start = 24.dp,
                            bottom = 8.dp,
                        ),
                        onClick = {
                            bottomSheetManager.showEditFavoritesSheet()
                        }) {
                        Text(stringResource(I18nR.string.menu_item_edit_favs))
                        Icon(
                            modifier = Modifier
                                .padding(start = ButtonDefaults.IconSpacing)
                                .requiredSize(ButtonDefaults.IconSize),
                            painter = painterResource(BaseR.drawable.open_in_new_20px),
                            contentDescription = null
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ColumnScope.ConfigureMusicWidget(
    widget: MusicWidget,
    onWidgetUpdated: (MusicWidget) -> Unit,
) {
    val context = LocalContext.current

    OutlinedCard {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            SwitchPreference(
                title = stringResource(I18nR.string.music_widget_interactive_progress_bar),
                iconPadding = false,
                value = widget.config.interactiveProgressBar,
                onValueChanged = {
                    onWidgetUpdated(widget.copy(config = widget.config.copy(interactiveProgressBar = it)))
                }
            )
        }
    }

    TextButton(
        modifier = Modifier
            .align(Alignment.CenterHorizontally),
        contentPadding = PaddingValues(
            end = 16.dp,
            top = 8.dp,
            start = 24.dp,
            bottom = 8.dp,
        ),
        onClick = {
            context.startActivity(
                Intent(
                    context,
                    SettingsActivity::class.java
                ).apply {
                    putExtra(
                        SettingsActivity.EXTRA_ROUTE,
                        SettingsActivity.ROUTE_MEDIA_INTEGRATION,
                    )
                })
        }) {
        Text(stringResource(I18nR.string.widget_config_music_integration_settings))
        Icon(
            modifier = Modifier
                .padding(start = ButtonDefaults.IconSpacing)
                .requiredSize(ButtonDefaults.IconSize),
            painter = painterResource(BaseR.drawable.open_in_new_20px), contentDescription = null
        )
    }
}

