package de.mm20.launcher2.ui.desktopmode
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.app.ActivityOptions
import android.content.pm.ApplicationInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.Display
import android.view.WindowManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.desktopmode.DesktopModeManager
import de.mm20.launcher2.preferences.ui.DesktopModeSettings
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import de.mm20.launcher2.ui.ktx.toPixels
import org.koin.compose.koinInject

@Composable
fun DesktopStartMenu(onDismiss: () -> Unit) {
    val viewModel: DesktopStartMenuVM = viewModel()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val desktopModeManager = koinInject<DesktopModeManager>()
    val freeformActive by desktopModeManager.freeformActiveInSystem.collectAsStateWithLifecycle()
    val desktopModeSettings = koinInject<DesktopModeSettings>()
    val iconSize by desktopModeSettings.gridIconSize.collectAsStateWithLifecycle(48)

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(DesktopStartCategory.All) }

    // Favorites are the pinned desktop apps; the rest come from each app's
    // declared ApplicationInfo category, resolved off the main thread.
    val workspaceViewModel: DesktopWorkspaceVM = viewModel()
    val pinnedApps by workspaceViewModel.pinnedApps.collectAsStateWithLifecycle()
    val favoriteKeys = remember(pinnedApps) { pinnedApps.map { it.key }.toSet() }
    val buckets by produceState<Map<String, DesktopStartCategory>>(emptyMap(), apps) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            apps.associate { app ->
                val info = runCatching {
                    context.packageManager.getApplicationInfo(app.componentName.packageName, 0)
                }.getOrNull()
                app.key to desktopStartCategory(
                    category = info?.category ?: ApplicationInfo.CATEGORY_UNDEFINED,
                    isSystem = info != null && info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                )
            }
        }
    }

    val filteredApps = remember(apps, searchQuery, selectedCategory, favoriteKeys, buckets) {
        apps.filter { app ->
            val labelMatches = searchQuery.isBlank() || (app.labelOverride ?: app.label).contains(searchQuery, ignoreCase = true)
            val categoryMatches = when (selectedCategory) {
                DesktopStartCategory.All -> true
                DesktopStartCategory.Favorites -> app.key in favoriteKeys
                // Until categories resolve, keep apps visible instead of
                // flashing an empty grid.
                else -> buckets[app.key]?.let { it == selectedCategory } ?: true
            }
            labelMatches && categoryMatches
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onDismiss() })
            },
        contentAlignment = Alignment.TopStart,
    ) {
        Surface(
            modifier = Modifier
                .padding(start = 12.dp, top = DesktopTaskbarHeight + 8.dp)
                .fillMaxWidth(0.96f)
                .widthIn(max = 480.dp)
                .fillMaxHeight(0.92f)
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                // 1. KDE AppGrid Top Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(I18nR.string.search_bar_placeholder)) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            TextButton(onClick = { searchQuery = "" }) {
                                Text(stringResource(I18nR.string.cfit_desktop_search_clear))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )

                Row(Modifier.weight(1f).fillMaxWidth()) {
                    // 2. Left Category Sidebar
                    Column(
                        modifier = Modifier
                            .width(110.dp)
                            .fillMaxHeight()
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DesktopStartCategory.entries.forEach { category ->
                            Surface(
                                onClick = { selectedCategory = category },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selectedCategory == category) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                contentColor = if (selectedCategory == category) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                                    .semantics { selected = selectedCategory == category }
                            ) {
                                Text(
                                    text = stringResource(category.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    // 3. AppGrid Grid View
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (filteredApps.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(stringResource(I18nR.string.od_no_results), style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 96.dp),
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(filteredApps, key = { index, app -> "${app.key}#$index" }) { _, app ->
                                    val iconSizePx = iconSize.dp.toPixels().toInt()
                                    val icon by remember(app.key, iconSizePx) { viewModel.getIcon(app, iconSizePx) }.collectAsStateWithLifecycle(null)
                                    var appContextMenuOpen by remember { mutableStateOf(false) }
                                    Box {
                                        @OptIn(ExperimentalFoundationApi::class)
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .combinedClickable(
                                                    onClickLabel = stringResource(
                                                        I18nR.string.cfit_desktop_launch_app,
                                                        app.labelOverride ?: app.label,
                                                    ),
                                                    onLongClickLabel = stringResource(
                                                        I18nR.string.cfit_desktop_app_options,
                                                        app.labelOverride ?: app.label,
                                                    ),
                                                    onClick = {
                                                        launchOnDisplay(context, app, freeformActive)
                                                        onDismiss()
                                                    },
                                                    onLongClick = {
                                                        appContextMenuOpen = true
                                                    }
                                                )
                                                .padding(8.dp)
                                        ) {
                                            ShapedLauncherIcon(size = 40.dp, icon = { icon })
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = app.labelOverride ?: app.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        androidx.compose.material3.DropdownMenu(
                                            expanded = appContextMenuOpen,
                                            onDismissRequest = { appContextMenuOpen = false }
                                        ) {
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(I18nR.string.cfit_desktop_app_info)) },
                                                onClick = {
                                                    appContextMenuOpen = false
                                                    val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                        data = android.net.Uri.fromParts("package", app.componentName.packageName, null)
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                    runCatching { context.startActivity(intent) }
                                                },
                                                leadingIcon = { Icon(painterResource(BaseR.drawable.info_24px), null) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

            }
        }
    }
}

private var freeformLaunchCount = 0

/**
 * Launches [app] onto the same display this composable is currently shown on. When
 * [freeformActive] is true (the OS-level `enable_freeform_support` setting is on), also hints a
 * cascading window size/position via [ActivityOptions.setLaunchBounds] - this is a plain public
 * API, no hidden APIs involved. If freeform isn't active, setLaunchBounds is never called and the
 * OS falls back to launching the app fullscreen on the external display, which is the intended
 * degrade path when freeform isn't available.
 */
private fun launchOnDisplay(context: Context, app: Application, freeformActive: Boolean) {
    val displayId = context.displayIdCompat()
    val options = ActivityOptions.makeBasic().apply {
        launchDisplayId = displayId
    }
    if (freeformActive) {
        options.setLaunchBounds(freeformBounds(context, freeformLaunchCount++))
    }
    app.launch(context, options.toBundle())
}

private fun Context.displayIdCompat(): Int {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        display.displayId
    } else {
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.displayId
            ?: Display.DEFAULT_DISPLAY
    }
}

/** Start-menu categories. [All] and [Favorites] are not package categories. */
internal enum class DesktopStartCategory(@param:androidx.annotation.StringRes val labelRes: Int) {
    All(I18nR.string.cfit_desktop_cat_all),
    Favorites(I18nR.string.cfit_desktop_cat_favorites),
    Comms(I18nR.string.cfit_desktop_cat_comms),
    Media(I18nR.string.cfit_desktop_cat_media),
    Tools(I18nR.string.cfit_desktop_cat_tools),
    System(I18nR.string.cfit_desktop_cat_system),
}

/**
 * Buckets an app by its declared category. System apps always land in
 * [DesktopStartCategory.System]; undeclared apps land in Tools so they stay
 * reachable from a category instead of only from All.
 */
internal fun desktopStartCategory(category: Int, isSystem: Boolean): DesktopStartCategory = when {
    isSystem -> DesktopStartCategory.System
    category == ApplicationInfo.CATEGORY_SOCIAL -> DesktopStartCategory.Comms
    category == ApplicationInfo.CATEGORY_AUDIO ||
        category == ApplicationInfo.CATEGORY_VIDEO ||
        category == ApplicationInfo.CATEGORY_IMAGE ||
        category == ApplicationInfo.CATEGORY_GAME -> DesktopStartCategory.Media
    else -> DesktopStartCategory.Tools
}
