package de.mm20.launcher2.ui.desktopmode
import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.Display
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.desktopmode.DesktopModeManager
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import de.mm20.launcher2.ui.common.SearchablePicker
import de.mm20.launcher2.ui.component.DismissableBottomSheet
import de.mm20.launcher2.ui.ktx.toPixels
import de.mm20.launcher2.ui.common.TelosActivityIntents
import org.koin.compose.koinInject

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DesktopWorkspace(
    modifier: Modifier = Modifier,
    onOpenThemeSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val viewModel: DesktopWorkspaceVM = viewModel()
    val desktopManager = koinInject<DesktopModeManager>()
    val pinnedApps by viewModel.pinnedApps.collectAsStateWithLifecycle()
    val freeformActive by desktopManager.freeformActiveInSystem.collectAsStateWithLifecycle(false)
    val desktopModeSettings = koinInject<de.mm20.launcher2.preferences.ui.DesktopModeSettings>()
    val keyboardShortcuts by desktopModeSettings.hardwareKeyboardShortcuts.collectAsStateWithLifecycle(true)

    var showContextMenu by remember { mutableStateOf(false) }
    var contextMenuOffset by remember { mutableStateOf(IntOffset.Zero) }

    var showAddShortcutPicker by remember { mutableStateOf(false) }

    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            viewModel.setDesktopWallpaper(uri)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (!keyboardShortcuts) Modifier
                else Modifier.onPreviewKeyEvent { event ->
                    !(event.type != KeyEventType.KeyDown || !event.isMetaPressed) && when (event.key) {
                        Key.Enter -> {
                            de.mm20.launcher2.ui.common.openExternalTermux(context)
                            true
                        }

                        else -> false
                    }
                }
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { offset ->
                        contextMenuOffset = IntOffset(offset.x.toInt(), offset.y.toInt())
                        showContextMenu = true
                    },
                )
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Press &&
                            event.buttons.isSecondaryPressed
                        ) {
                            val pos = event.changes.firstOrNull()?.position
                            if (pos != null) {
                                contextMenuOffset = IntOffset(pos.x.toInt(), pos.y.toInt())
                                showContextMenu = true
                            }
                        }
                    }
                }
            }
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 80.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(pinnedApps, key = { index, app -> "${app.key}#$index" }) { _, app ->
                var showAppMenu by remember { mutableStateOf(false) }
                var confirmUnpin by remember { mutableStateOf(false) }

                val iconSizePx = 48.dp.toPixels().toInt()
                val iconFlow = remember(app) { viewModel.getIcon(app, iconSizePx) }
                val icon by iconFlow.collectAsStateWithLifecycle(null)

                Box(modifier = Modifier.size(80.dp, 100.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .combinedClickable(
                                onClickLabel = stringResource(
                                    I18nR.string.cfit_desktop_launch_app, app.labelOverride ?: app.label,
                                ),
                                onLongClickLabel = stringResource(
                                    I18nR.string.cfit_desktop_app_options, app.labelOverride ?: app.label,
                                ),
                                onClick = {
                                    launchOnDisplay(context, app, freeformActive)
                                },
                                onLongClick = { showAppMenu = true }
                            )
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (icon != null) {
                            ShapedLauncherIcon(
                                icon = { icon },
                                size = 48.dp,
                                badge = { null }
                            )
                        } else {
                            Icon(
                                painterResource(BaseR.drawable.android_24px),
                                contentDescription = null,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = app.labelOverride ?: app.label,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Color.White,
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.8f),
                                    offset = Offset(1f, 1f),
                                    blurRadius = 4f
                                )
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    TelosDropdownMenu(
                        expanded = showAppMenu,
                        onDismissRequest = { showAppMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.menu_launch)) },
                            onClick = {
                                showAppMenu = false
                                launchOnDisplay(context, app, freeformActive)
                            },
                            leadingIcon = { Icon(painterResource(BaseR.drawable.open_in_new_24px), null) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.menu_favorites_unpin)) },
                            onClick = {
                                showAppMenu = false
                                confirmUnpin = true
                            },
                            leadingIcon = { Icon(painterResource(BaseR.drawable.star_24px_filled), null) }
                        )
                    }
                    if (confirmUnpin) {
                        AlertDialog(
                            onDismissRequest = { confirmUnpin = false },
                            title = { Text(stringResource(I18nR.string.cfit_desktop_unpin_title)) },
                            text = {
                                Text(stringResource(
                                    I18nR.string.cfit_desktop_unpin_body, app.labelOverride ?: app.label,
                                ))
                            },
                            confirmButton = {
                                TextButton(onClick = { confirmUnpin = false; viewModel.unpin(app) }) {
                                    Text(stringResource(I18nR.string.menu_favorites_unpin))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { confirmUnpin = false }) {
                                    Text(stringResource(I18nR.string.hc_cancel))
                                }
                            },
                        )
                    }
                }
            }
        }

        // Desktop Wallpaper Context Menu
        if (showContextMenu) {
            // Using a simple popup or dropdown. Due to constraints, DropdownMenu without an anchor wraps at 0,0
            // To position it precisely we could use a Popup, but for this milestone DropdownMenu with Box offset works.
            Box(modifier = Modifier.offset { contextMenuOffset }) {
                TelosDropdownMenu(
                    expanded = showContextMenu,
                    onDismissRequest = { showContextMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.telos_change_wallpaper)) },
                        onClick = {
                            showContextMenu = false
                            wallpaperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        leadingIcon = { Icon(painterResource(BaseR.drawable.image_search_24px), null) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.telos_desktop_settings)) },
                        onClick = {
                            showContextMenu = false
                            val intent = TelosActivityIntents.settings(context, "settings/desktopmode")
                            val options = ActivityOptions.makeBasic().apply {
                                launchDisplayId = context.displayIdCompat()
                            }
                            context.startActivity(intent, options.toBundle())
                        },
                        leadingIcon = { Icon(painterResource(BaseR.drawable.settings_24px), null) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.cfit_desktop_theme_menu)) },
                        onClick = {
                            showContextMenu = false
                            onOpenThemeSettings()
                        },
                        leadingIcon = { Icon(painterResource(BaseR.drawable.palette_24px), null) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.telos_add_shortcut)) },
                        onClick = {
                            showContextMenu = false
                            showAddShortcutPicker = true
                        },
                        leadingIcon = { Icon(painterResource(BaseR.drawable.add_24px), null) }
                    )
                }
            }
        }
    }

    if (showAddShortcutPicker) {
        DismissableBottomSheet(
            expanded = true,
            onDismissRequest = { showAddShortcutPicker = false }
        ) {
            SearchablePicker(
                modifier = Modifier.fillMaxWidth().height(400.dp),
                value = null,
                onValueChanged = { searchable ->
                    if (searchable is Application) {
                        viewModel.pinApp(searchable)
                    }
                    showAddShortcutPicker = false
                }
            )
        }
    }
}

private var freeformLaunchCount = 0

private fun launchOnDisplay(context: Context, app: Application, freeformActive: Boolean) {
    val displayId = context.displayIdCompat()
    val options = ActivityOptions.makeBasic().apply {
        launchDisplayId = displayId
    }
    if (freeformActive) {
        options.launchBounds = freeformBounds(context, freeformLaunchCount++)
    }
    app.launch(context, options.toBundle())
}

private fun Context.displayIdCompat(): Int {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        display.displayId ?: Display.DEFAULT_DISPLAY
    } else {
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.displayId ?: 0
    }
}
