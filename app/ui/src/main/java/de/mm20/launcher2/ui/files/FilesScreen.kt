package de.mm20.launcher2.ui.files

import de.mm20.launcher2.services.files.vault.VaultPath
import de.mm20.launcher2.services.files.vault.VaultSessions

import de.mm20.launcher2.services.files.ArchivePath

import de.mm20.launcher2.services.files.FsEntry
import de.mm20.launcher2.services.files.nameOf

import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.TelosCyberAppBarTitle
import de.mm20.launcher2.ui.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import de.mm20.launcher2.ui.component.dragSelectGrid
import de.mm20.launcher2.ui.component.dragSelectList
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation3.runtime.NavKey
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.collectAsState
import de.mm20.launcher2.preferences.ui.PerformanceSettings
import org.koin.compose.koinInject
import de.mm20.launcher2.ui.component.rememberVirtualAppBlur
import de.mm20.launcher2.ui.component.virtualAppElevated
import de.mm20.launcher2.ui.component.virtualAppGlass
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.virtualAppSurface
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import de.mm20.launcher2.services.files.remote.ConnectionsRoute
import de.mm20.launcher2.services.files.remote.RemotePath
import java.io.File

@Serializable
data object FilesRoute : NavKey

internal typealias Icons = de.mm20.launcher2.base.R.drawable

/** From this many bytes to fetch from a network storage, sharing asks first */
internal const val SHARE_WARN_BYTES = 50L * 1024 * 1024

internal fun hasAllFilesAccess(context: android.content.Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

/**
 * Telos Files: a file manager. The layout follows Solid Explorer (storage drawer, breadcrumbs,
 * selection bar, paste bar, tinted type icons) and MiXplorer (details such as permissions and
 * checksums, root tools).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilesBrowser(vm: FilesViewModel, handlesBack: Boolean = true) {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val scope = rememberCoroutineScope()
    val setVideoWallpaper = de.mm20.launcher2.ui.media.rememberVideoWallpaperAction()
    val filesPrefs = remember { context.getSharedPreferences("telos_files", android.content.Context.MODE_PRIVATE) }
    val (compactList, setCompactList) = de.mm20.launcher2.ui.component.rememberCompactList("files")
    var ftpPath by remember { mutableStateOf<String?>(null) }
    ftpPath?.let { path -> de.mm20.launcher2.services.files.remote.FilesFtpServerDialog(path) { ftpPath = null } }
    var lockOnOpen by remember { mutableStateOf(filesPrefs.getBoolean("lock_on_open", false)) }

    var hasAccess by remember { mutableStateOf(hasAllFilesAccess(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasAccess = hasAllFilesAccess(context); vm.refreshVolumes(); vm.reloadConnections(); vm.reload() }
    val legacyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { hasAccess = hasAllFilesAccess(context) }

    if (!hasAccess) {
        AccessGate(onAllow = {
            if (Build.VERSION.SDK_INT >= 30) {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
                }.onFailure { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            } else {
                legacyPermission.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
            }
        })
        return
    }

    val drawer = rememberDrawerState(DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }
    val blur = rememberVirtualAppBlur()
    val bar = virtualAppElevated()
    LaunchedEffect(vm.message) { vm.message?.let { snackbar.showSnackbar(it); vm.message = null } }

    var searching by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<FilesDialog?>(null) }
    var showTrash by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    if (showApps) FilesAppManagerDialog { showApps = false }
    var showTransfers by remember { mutableStateOf(false) }
    var encryptionEntry by remember { mutableStateOf<Pair<FsEntry, Boolean>?>(null) }
    encryptionEntry?.let { (entry, decrypt) -> FilesEncryptionDialog(java.io.File(entry.path), decrypt,
        { encryptionEntry = null }, { encryptionEntry = null; vm.clearSelection(); vm.reload(); vm.onFilesChanged() }) }
    var showCollections by remember { mutableStateOf(false) }
    var sharingPath by remember { mutableStateOf<String?>(null) }
    sharingPath?.let { FilesSharingDialog(it) { sharingPath = null } }
    var showToolbarSettings by remember { mutableStateOf(false) }
    var toolbarConfig by remember { mutableStateOf(FilesToolbarPreferences.read(context)) }
    val compactToolbar = de.mm20.launcher2.ui.component.compactActionBar(4 + toolbarConfig.actions.size)
    val localTransfers by vm.transferQueue.items.collectAsState()
    LaunchedEffect(localTransfers.count { it.status in setOf(FilesTransferQueue.Status.COMPLETE, FilesTransferQueue.Status.ORIGINAL_RETAINED, FilesTransferQueue.Status.FAILED, FilesTransferQueue.Status.CANCELLED) }) {
        vm.reload(); vm.onFilesChanged()
    }
    if (showTransfers) FilesTransfersDialog(vm.transferQueue) { showTransfers = false }
    if (showToolbarSettings) FilesToolbarSettingsDialog(toolbarConfig, { showToolbarSettings = false }) { config ->
        FilesToolbarPreferences.write(context, config); toolbarConfig = config; showToolbarSettings = false
    }
    var showSearchFilters by remember { mutableStateOf(false) }
    if (showSearchFilters) FilesSearchDialog(vm) { showSearchFilters = false }
    if (showTrash) de.mm20.launcher2.ui.trash.TrashDialog({ showTrash = false }, { vm.reload(); vm.onFilesChanged() })
    var analysisPath by remember { mutableStateOf<String?>(null) }
    analysisPath?.let { StorageAnalysisDialog(it, vm::open, { analysisPath = null }) }
    var viewMenu by remember { mutableStateOf(false) }
    var peekEntry by remember { mutableStateOf<FsEntry?>(null) }
    val keyboardFocus = remember { FocusRequester() }
    LaunchedEffect(handlesBack) { if (handlesBack) keyboardFocus.requestFocus() }
    val performanceSettings: PerformanceSettings = koinInject()
    val reduceFlow = remember(performanceSettings) { performanceSettings.reduceAnimations }
    val reduceAnimations by reduceFlow.collectAsState(false)
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val gridMode = vm.viewMode != 0
    // the place in the folder stays when the view changes; a new folder starts at the top
    LaunchedEffect(gridMode) {
        if (gridMode) gridState.scrollToItem(listState.firstVisibleItemIndex) else listState.scrollToItem(gridState.firstVisibleItemIndex)
    }
    LaunchedEffect(vm.path) { listState.scrollToItem(0); gridState.scrollToItem(0) }

    BackHandler(handlesBack && drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(handlesBack && !drawer.isOpen) {
        if (searching && vm.query.isEmpty() && vm.searchResults == null) searching = false
        else if (!vm.up()) backStack.removeLastOrNull()
        if (vm.query.isEmpty()) searching = false
    }

    val selecting = vm.selection.isNotEmpty()
    val shown = vm.visible
    val onOpenEntry: (FsEntry) -> Unit = { entry ->
        when {
            vm.selection.isNotEmpty() -> vm.toggleSelected(entry)
            entry.isDir && !RemotePath.isRemote(entry.path) && !ArchivePath.isArchive(entry.path) && !de.mm20.launcher2.services.files.vault.VaultPath.isVault(entry.path) &&
                de.mm20.launcher2.services.files.vault.VaultPath.isVaultFolder(java.io.File(entry.path)) ->
                if (de.mm20.launcher2.services.files.vault.VaultSessions.isUnlocked(entry.path)) vm.open(de.mm20.launcher2.services.files.vault.VaultPath.build(entry.path, "/")) else dialog = FilesDialog.Unlock(entry)
            entry.isDir -> vm.open(entry.path)
            !entry.isDir && entry.name.lowercase().let { it.endsWith(".apks") || it.endsWith(".apkm") || it.endsWith(".xapk") } -> {
                val root = vm.rootMode
                val adb = vm.shizukuMode
                scope.launch {
                    val uri = FileActions.uriFor(context, entry.path, root, adb)
                    if (uri != null) {
                        context.startActivity(
                            Intent(context, de.mm20.launcher2.ui.store.ApkInstallActivity::class.java)
                                .setData(uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        )
                    } else {
                        android.widget.Toast.makeText(context, I18nR.string.au_files_cannot_open_file, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                Unit
            }
            ArchivePath.canOpen(entry.name) && !de.mm20.launcher2.ui.media.docs.DocumentTypes.supports(entry.name) && !RemotePath.isRemote(entry.path) && !ArchivePath.isArchive(entry.path) -> dialog = FilesDialog.Archive(entry)
            RemotePath.isRemote(entry.path) && (entry.kind == FileKind.Video || entry.kind == FileKind.Audio) -> FileActions.playRemoteVideo(context, entry, vm.entries)
            (RemotePath.isRemote(entry.path) || ArchivePath.isArchive(entry.path) || de.mm20.launcher2.services.files.vault.VaultPath.isVault(entry.path)) -> vm.download(entry) { file ->
                scope.launch { FileActions.open(context, FsEntry(file.path, file.name, false, file.length(), file.lastModified()), emptyList(), false) }
            }
            else -> { val root = vm.rootMode; val adb = vm.shizukuMode; scope.launch { FileActions.open(context, entry, vm.entries, root, adb) }; Unit }
        }
    }
    val onInstallWork: (FsEntry) -> Unit = { entry ->
        fun openInstaller(path: String, root: Boolean, adb: Boolean) {
            scope.launch {
                val uri = FileActions.uriFor(context, path, root, adb)
                val opened = uri != null && runCatching {
                    context.startActivity(
                        Intent(context, de.mm20.launcher2.ui.store.ApkInstallActivity::class.java)
                            .setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    )
                }.isSuccess
                if (!opened) android.widget.Toast.makeText(context, I18nR.string.au_files_cannot_open_file, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        if (RemotePath.isRemote(entry.path) || ArchivePath.isArchive(entry.path) || de.mm20.launcher2.services.files.vault.VaultPath.isVault(entry.path)) {
            vm.download(entry) { file -> openInstaller(file.path, false, false) }
        } else openInstaller(entry.path, vm.rootMode, vm.shizukuMode)
    }

    if (showCollections) FilesCollectionsDialog(vm, { showCollections = false }) { entry ->
        showCollections = false; vm.clearSelection(); onOpenEntry(entry)
    }

    ModalNavigationDrawer(
        modifier = Modifier.navigationBarsPadding().focusRequester(keyboardFocus).onPreviewKeyEvent { event ->
            if (!handlesBack || event.type != KeyEventType.KeyDown) false else when {
                event.isCtrlPressed && event.key == Key.F && vm.path != null -> { searching = true; true }
                event.key == Key.Escape && searching -> { searching = false; vm.clearSearch(); true }
                event.isCtrlPressed && event.key == Key.R -> { vm.reload(); true }
                searching -> false
                event.isCtrlPressed && event.key == Key.A -> { vm.selectAll(); true }
                event.isCtrlPressed && event.key == Key.C && selecting -> { vm.copyToClipboard(false); true }
                event.isCtrlPressed && event.key == Key.X && selecting -> { vm.copyToClipboard(true); true }
                event.isCtrlPressed && event.key == Key.V && vm.clipboard != null && vm.task == null -> { vm.paste(); true }
                event.isCtrlPressed && event.key == Key.H -> { vm.toggleHidden(); true }
                event.isCtrlPressed && event.key == Key.N && vm.path != null -> { dialog = FilesDialog.NewFolder; true }
                event.isAltPressed && event.key == Key.DirectionUp -> vm.up()
                event.key == Key.Backspace && !selecting -> vm.up()
                event.key == Key.Escape && selecting -> { vm.clearSelection(); true }
                event.key == Key.Delete && selecting -> { dialog = FilesDialog.Delete(vm.selectedEntries()); true }
                event.key == Key.F2 && selecting -> {
                    val picked = vm.selectedEntries()
                    dialog = picked.singleOrNull()?.let { FilesDialog.Rename(it) } ?: FilesDialog.BatchRename(picked); true
                }
                else -> false
            }
        }.focusable(),
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(0.86f),
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                StorageDrawer(
                    vm = vm,
                    onGo = { target -> vm.open(target); scope.launch { drawer.close() } },
                    onRoot = { scope.launch { drawer.close() }; if (vm.rootMode) vm.disableRoot() else dialog = FilesDialog.EnableRoot },
                    onManage = { scope.launch { drawer.close() }; backStack.add(ConnectionsRoute) },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Column(Modifier.virtualAppGlass(blur, bar)) {
                    when {
                        selecting -> SelectionBar(
                            count = vm.selection.size,
                            single = vm.selectedEntries().singleOrNull(),
                            onClose = vm::clearSelection,
                            onSelectAll = vm::selectAll,
                            onCopy = { vm.copyToClipboard(false) },
                            onCut = { vm.copyToClipboard(true) },
                            onDelete = { dialog = FilesDialog.Delete(vm.selectedEntries()) },
                            onShare = {
                                val picked = vm.selectedEntries()
                                val bytes = vm.shareDownloadBytes(picked)
                                if (bytes >= SHARE_WARN_BYTES) dialog = FilesDialog.ShareLarge(picked, bytes) else vm.shareEntries(picked)
                            },
                            onWallpaper = vm.selectedEntries().singleOrNull()?.takeIf {
                                it.kind == FileKind.Video && !it.isLink && !vm.rootMode &&
                                    it.path.startsWith("/") && !RemotePath.isRemote(it.path) &&
                                    !ArchivePath.isArchive(it.path) && !de.mm20.launcher2.services.files.vault.VaultPath.isVault(it.path)
                            }?.let { entry -> { setVideoWallpaper(Uri.fromFile(java.io.File(entry.path))) } },
                            onRename = { val picked = vm.selectedEntries(); dialog = picked.singleOrNull()?.let { FilesDialog.Rename(it) } ?: FilesDialog.BatchRename(picked) },
                            onCompress = { dialog = FilesDialog.Compress(vm.selectedEntries()) },
                            onProperties = { vm.selectedEntries().singleOrNull()?.let { dialog = FilesDialog.Properties(it) } },
                            onPreview = vm.selectedEntries().singleOrNull()?.let { entry -> { peekEntry = entry } },
                            onInstallWork = vm.selectedEntries().singleOrNull()?.takeIf { !it.isDir && it.name.endsWith(".apk", ignoreCase = true) }
                                ?.let { entry -> { onInstallWork(entry) } },
                            onBookmark = { vm.selectedEntries().singleOrNull()?.let { vm.toggleBookmark(it.path); vm.clearSelection() } },
                            onEncrypt = vm.selectedEntries().singleOrNull()?.takeIf { !vm.rootMode && !it.isDir && !it.isLink && !RemotePath.isRemote(it.path) && !ArchivePath.isArchive(it.path) && !de.mm20.launcher2.services.files.vault.VaultPath.isVault(it.path) }?.let { entry -> { encryptionEntry = entry to false } },
                            onDecrypt = vm.selectedEntries().singleOrNull()?.takeIf { !vm.rootMode && !it.isDir && !it.isLink && it.name.endsWith(".telos-aes", true) && !RemotePath.isRemote(it.path) && !ArchivePath.isArchive(it.path) && !de.mm20.launcher2.services.files.vault.VaultPath.isVault(it.path) }?.let { entry -> { encryptionEntry = entry to true } },
                            onOpenAsArchive = vm.selectedEntries().singleOrNull()
                                ?.takeIf { !it.isDir && de.mm20.launcher2.ui.media.docs.DocumentTypes.supports(it.name) && ArchivePath.canOpen(it.name) && !RemotePath.isRemote(it.path) && !ArchivePath.isArchive(it.path) }
                                ?.let { archive -> { dialog = FilesDialog.Archive(archive); vm.clearSelection() } },
                        )
                        searching -> SearchBar(
                            query = vm.query,
                            onQuery = vm::search,
                            onClose = { searching = false; vm.clearSearch() },
                            onFilters = { showSearchFilters = true },
                        )
                        else -> TopAppBar(
                            title = {
                                TelosCyberAppBarTitle(
                                    title = vm.path?.let { vm.connectionName(it)?.takeIf { _ -> RemotePath.isRoot(it) } ?: if (ArchivePath.isRoot(it)) nameOf(ArchivePath.archiveOf(it)) else if (de.mm20.launcher2.services.files.vault.VaultPath.isRoot(it)) nameOf(de.mm20.launcher2.services.files.vault.VaultPath.vaultOf(it)) else nameOf(it) } ?: stringResource(I18nR.string.hc_telos_files),
                                    status = stringResource(I18nR.string.hc_telos_files),
                                    statusColor = TelosCyber.NeonCyan,
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = { scope.launch { drawer.open() } }) {
                                    Icon(painterResource(Icons.storage_24px), contentDescription = stringResource(I18nR.string.hc_storage))
                                }
                            },
                            actions = {
                                if (vm.path != null) {
                                    if (!compactToolbar) IconButton(onClick = { vm.path?.let { dialog = FilesDialog.TelosDrop(it) } }) {
                                        Icon(painterResource(BaseR.drawable.share_24px), contentDescription = "Telos Drop")
                                    }
                                    IconButton(onClick = { searching = true }) {
                                        Icon(painterResource(Icons.search_24px), contentDescription = stringResource(I18nR.string.hc_search))
                                    }
                                }
                                if (!compactToolbar) toolbarConfig.actions.forEach { action ->
                                if (vm.path != null && action == FilesToolbarAction.View) Box {
                                    IconButton(onClick = { viewMenu = true }) {
                                        Icon(
                                            painterResource(when (vm.viewMode) { 1 -> Icons.apps_24px; 2 -> Icons.dashboard_2_24px; else -> Icons.table_rows_24px }),
                                            contentDescription = stringResource(I18nR.string.au22_files_view_mode),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = viewMenu,
                                        onDismissRequest = { viewMenu = false },
                                        containerColor = virtualAppPopup(),
                                    ) {
                                        listOf(
                                            Triple(0, I18nR.string.au22_files_view_list, Icons.table_rows_24px),
                                            Triple(1, I18nR.string.au22_files_view_grid_medium, Icons.apps_24px),
                                            Triple(2, I18nR.string.au22_files_view_grid_large, Icons.dashboard_2_24px),
                                        ).forEach { (mode, label, icon) ->
                                            DropdownMenuItem(
                                                text = { Text(stringResource(label)) },
                                                leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
                                                trailingIcon = { if (vm.viewMode == mode) Icon(painterResource(Icons.check_24px), contentDescription = null) },
                                                onClick = { viewMenu = false; vm.updateViewMode(mode) },
                                            )
                                        }
                                        HorizontalDivider()
                                        de.mm20.launcher2.ui.component.ListDensityMenuItems(compactList) { value -> viewMenu = false; setCompactList(value) }
                                    }
                                }
                                if (action != FilesToolbarAction.View) {
                                    val label = when (action) {
                                        FilesToolbarAction.Sort -> I18nR.string.hc_sort_by_2
                                        FilesToolbarAction.Hidden -> if (vm.showHidden) I18nR.string.hf_files_hide_hidden else I18nR.string.hf_files_show_hidden
                                        else -> I18nR.string.hc_refresh
                                    }
                                    IconButton(onClick = { when (action) {
                                        FilesToolbarAction.Sort -> dialog = FilesDialog.Sort
                                        FilesToolbarAction.Hidden -> vm.toggleHidden()
                                        else -> { vm.reload(); vm.refreshVolumes() }
                                    } }) {
                                        Icon(painterResource(when (action) {
                                            FilesToolbarAction.Sort -> Icons.tune_24px
                                            FilesToolbarAction.Hidden -> Icons.visibility_24px
                                            else -> Icons.restart_alt_24px
                                        }), contentDescription = stringResource(label))
                                    }
                                }
                                }
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(painterResource(Icons.more_vert_24px), contentDescription = stringResource(I18nR.string.hc_more))
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                        containerColor = virtualAppPopup(),
                                    ) {
                                        if (compactToolbar && vm.path != null) DropdownMenuItem(
                                            text = { Text("Telos Drop") },
                                            onClick = { menuOpen = false; vm.path?.let { dialog = FilesDialog.TelosDrop(it) } },
                                        )
                                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_files_collections)) }, onClick = { menuOpen = false; showCollections = true })
                                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_apps)) }, onClick = { menuOpen = false; showApps = true })
                                        vm.path?.takeIf { !vm.rootMode && !RemotePath.isRemote(it) && !ArchivePath.isArchive(it) && !de.mm20.launcher2.services.files.vault.VaultPath.isVault(it) }?.let { folder ->
                                            DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_files_sharing_title)) }, onClick = { menuOpen = false; sharingPath = folder })
                                            DropdownMenuItem(text = { Text("FTP") }, onClick = { menuOpen = false; ftpPath = folder })
                                        }
                                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_files_transfers_title)) }, onClick = { menuOpen = false; showTransfers = true })
                                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_files_toolbar_title)) }, onClick = { menuOpen = false; showToolbarSettings = true })
                                        DropdownMenuItem(
                                            text = { Text(stringResource(if (lockOnOpen) I18nR.string.telos_files_lock_on_open_off else I18nR.string.telos_files_lock_on_open)) },
                                            onClick = {
                                                menuOpen = false
                                                val next = !lockOnOpen
                                                lockOnOpen = next
                                                filesPrefs.edit().putBoolean("lock_on_open", next).apply()
                                            },
                                        )
                                        if (vm.path != null && (compactToolbar || FilesToolbarAction.View !in toolbarConfig.actions)) {
                                            listOf(0 to I18nR.string.au22_files_view_list, 1 to I18nR.string.au22_files_view_grid_medium, 2 to I18nR.string.au22_files_view_grid_large).forEach { (mode, label) ->
                                                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { menuOpen = false; vm.updateViewMode(mode) })
                                            }
                                        }
                                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_trash_title)) }, onClick = { menuOpen = false; showTrash = true })
                                        if (vm.path != null) DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_files_search_filters)) }, onClick = { menuOpen = false; searching = true; showSearchFilters = true })
                                        if (vm.path != null && !vm.rootMode && !RemotePath.isRemote(vm.path!!) && !ArchivePath.isArchive(vm.path!!) && !de.mm20.launcher2.services.files.vault.VaultPath.isVault(vm.path!!))
                                            DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_files_analyze)) }, onClick = { menuOpen = false; analysisPath = vm.path })
                                        de.mm20.launcher2.ui.component.ListDensityMenuItems(compactList) { value -> menuOpen = false; setCompactList(value) }
                                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_sort_by_2)) }, onClick = { menuOpen = false; dialog = FilesDialog.Sort })
                                        DropdownMenuItem(text = { Text(if (vm.showHidden) stringResource(I18nR.string.hf_files_hide_hidden) else stringResource(I18nR.string.hf_files_show_hidden)) }, onClick = { menuOpen = false; vm.toggleHidden() })
                                        vm.path?.takeIf { de.mm20.launcher2.services.files.vault.VaultPath.isVault(it) }?.let { vp ->
                                            DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_lock_vault)) }, onClick = { menuOpen = false; vm.lockVault(de.mm20.launcher2.services.files.vault.VaultPath.vaultOf(vp)) })
                                        }
                                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_refresh)) }, onClick = { menuOpen = false; vm.reload(); vm.refreshVolumes() })
                                        vm.path?.let { p ->
                                            DropdownMenuItem(
                                                text = { Text(if (vm.isBookmarked(p)) stringResource(I18nR.string.hf_files_remove_favorite) else stringResource(I18nR.string.hc_add_to_favorites)) },
                                                onClick = { menuOpen = false; vm.toggleBookmark(p) },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(if (vm.shizukuMode) stringResource(I18nR.string.telos_files_shizuku) else if (vm.rootMode) stringResource(I18nR.string.hf_files_root_off) else stringResource(I18nR.string.hf_files_root_menu)) },
                                            onClick = { menuOpen = false; if (vm.rootMode) vm.disableRoot() else dialog = FilesDialog.EnableRoot },
                                        )
                                        if (!vm.rootMode) DropdownMenuItem(
                                            text = { Text(stringResource(I18nR.string.telos_files_shizuku)) },
                                            onClick = { menuOpen = false; vm.enableShizuku() },
                                        )
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                scrolledContainerColor = Color.Transparent,
                            ),
                        )
                    }
                    if (vm.path != null && !selecting) Breadcrumbs(vm) { vm.open(it) }
                    if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (vm.searchLimited) Text(stringResource(if (vm.path?.let { RemotePath.isRemote(it) } == true) I18nR.string.telos_files_remote_search_partial else I18nR.string.telos_files_search_limited), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelSmall)
                }
            },
            floatingActionButton = {
                if (vm.path != null && !selecting && vm.error == null) {
                    Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 12.dp)) {
                        FloatingActionButton(onClick = { addMenu = true }) { Icon(painterResource(Icons.add_24px), contentDescription = stringResource(I18nR.string.hc_new)) }
                        TelosDropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_new_folder)) }, onClick = { addMenu = false; dialog = FilesDialog.NewFolder })
                            DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_new_file)) }, onClick = { addMenu = false; dialog = FilesDialog.NewFile })
                        }
                    }
                }
            },
            bottomBar = {
                Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                    vm.task?.let { TaskBar(it) }
                    if (localTransfers.any { it.status in setOf(FilesTransferQueue.Status.RUNNING, FilesTransferQueue.Status.QUEUED, FilesTransferQueue.Status.PAUSED) })
                        TextButton(onClick = { showTransfers = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(I18nR.string.telos_files_transfers_title)) }
                    val clip = vm.clipboard
                    if (clip != null && vm.path != null && vm.task == null) PasteBar(
                        count = clip.paths.size, cut = clip.cut,
                        onPaste = vm::paste, onCancel = vm::clearClipboard,
                    )
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).background(virtualAppSurface())) {
                val current = vm.path
                when {
                    current == null -> HomePage(vm)
                    vm.error != null -> ErrorPage(
                        vm.error!!,
                        rootMode = vm.rootMode,
                        retrying = vm.loading,
                        onRetry = vm::reload,
                        onRoot = { dialog = FilesDialog.EnableRoot },
                    )
                    else -> Column(Modifier.fillMaxSize()) {
                        if (FileActions.isSystemPath(current, vm.rootMode)) RootBanner()
                        FolderFilmstrip(shown, vm.selection, vm::addToSelection, vm::toggleSelected) { onOpenEntry(it) }
                        if (shown.isEmpty() && !vm.loading) {
                            if (vm.query.isNotBlank()) de.mm20.launcher2.ui.component.SearchEmptyState(vm.query.trim(), Modifier.fillMaxSize(), onClear = vm::clearSearch)
                            else EmptyPage(stringResource(I18nR.string.hf_files_folder_empty))
                        } else {
                            val unique = remember(shown) { shown.distinctBy { it.path } }
                            Crossfade(targetState = gridMode, animationSpec = if (reduceAnimations) snap() else tween(200), label = "filesView") { isGrid ->
                                if (isGrid) {
                                    val large = vm.viewMode == 2
                                    val contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)
                                    LazyVerticalGrid(
                                        modifier = Modifier.dragSelectGrid(gridState, unique.map { it.path }, contentPadding, vm::addToSelection),
                                        state = gridState,
                                        columns = GridCells.Adaptive(if (large) 156.dp else 104.dp),
                                        contentPadding = contentPadding,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (large) 16.dp else 12.dp),
                                    ) {
                                        gridItems(unique, key = { it.path }) { e ->
                                            FileTile(
                                                e, e.path in vm.selection, selecting, large, reduceAnimations,
                                                onClick = { onOpenEntry(e) }, onLongClick = { vm.addToSelection(listOf(e.path)) },
                                                modifier = (if (reduceAnimations) Modifier else Modifier.animateItem()).then(fileDragSource(e, vm)),
                                            )
                                        }
                                    }
                                } else {
                                    LazyColumn(modifier = Modifier.dragSelectList(listState, unique.map { it.path }, vm::addToSelection), state = listState, contentPadding = PaddingValues(bottom = 96.dp)) {
                                        items(unique, key = { it.path }) { e ->
                                            FileRow(e, e.path in vm.selection, vm.rootMode, { onOpenEntry(e) }, { vm.addToSelection(listOf(e.path)) }, fileDragSource(e, vm), compact = compactList)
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

    FilesDialogs(vm, dialog) { dialog = null }
    vm.archivePrompt?.let { ArchivePasswordDialog(vm, it) }
    peekEntry?.let { e ->
        FilePeekSheet(e, onDismiss = { peekEntry = null }, onOpen = { vm.clearSelection(); onOpenEntry(e) }, onSelect = { vm.addToSelection(listOf(e.path)) })
    }
}

// ---------------------------------------------------------------- dialogs



// ---------------------------------------------------------------- bars
