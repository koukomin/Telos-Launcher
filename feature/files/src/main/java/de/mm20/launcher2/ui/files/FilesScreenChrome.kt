package de.mm20.launcher2.ui.files

import de.mm20.launcher2.services.files.vault.VaultPath

import de.mm20.launcher2.services.files.ArchivePath

import de.mm20.launcher2.services.files.FsEntry
import de.mm20.launcher2.services.files.joinPath
import de.mm20.launcher2.services.files.nameOf

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.telosTechCard
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import de.mm20.launcher2.ui.component.dragSelectGrid
import de.mm20.launcher2.ui.component.dragSelectList
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil.compose.AsyncImage
import de.mm20.launcher2.ui.component.rememberVirtualAppBlur
import de.mm20.launcher2.ui.component.virtualAppElevated
import de.mm20.launcher2.ui.component.virtualAppGlass
import de.mm20.launcher2.ui.component.virtualAppSurface
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.coroutines.launch
import de.mm20.launcher2.services.files.remote.RemotePath
import java.io.File


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionBar(
    count: Int, single: FsEntry?, onClose: () -> Unit, onSelectAll: () -> Unit, onCopy: () -> Unit, onCut: () -> Unit,
    onDelete: () -> Unit, onShare: () -> Unit, onRename: () -> Unit, onCompress: () -> Unit, onProperties: () -> Unit, onBookmark: () -> Unit,
    onWallpaper: (() -> Unit)? = null,
    onPreview: (() -> Unit)? = null, onOpenAsArchive: (() -> Unit)? = null, onInstallWork: (() -> Unit)? = null,
    onEncrypt: (() -> Unit)? = null, onDecrypt: (() -> Unit)? = null,
) {
    var more by remember { mutableStateOf(false) }
    val compact = de.mm20.launcher2.ui.component.compactActionBar(6)
    val selected = stringResource(I18nR.string.au_files_selected_count, count)
    val rename = stringResource(if (single != null) I18nR.string.hc_rename else I18nR.string.telos_files_batch_rename)
    TopAppBar(
        title = {
            TelosCyberHeading {
                Text(
                    if (compact) count.toString() else selected,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = selected },
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = { IconButton(onClick = onClose) { Icon(painterResource(Icons.close_24px), contentDescription = stringResource(I18nR.string.hc_close)) } },
        actions = {
            if (compact) {
                IconButton(onClick = onRename) { Icon(painterResource(Icons.edit_24px), contentDescription = rename) }
            } else {
                IconButton(onClick = onShare) { Icon(painterResource(Icons.share_24px), contentDescription = stringResource(I18nR.string.hc_share)) }
                IconButton(onClick = onCopy) { Icon(painterResource(Icons.content_copy_24px), contentDescription = stringResource(I18nR.string.hc_copy)) }
                IconButton(onClick = onCut) { Icon(painterResource(Icons.content_cut_24px), contentDescription = stringResource(I18nR.string.hc_cut)) }
                IconButton(onClick = onDelete) { Icon(painterResource(Icons.delete_24px), contentDescription = stringResource(I18nR.string.hc_delete)) }
            }
            Box {
                IconButton(onClick = { more = true }) { Icon(painterResource(Icons.more_vert_24px), contentDescription = stringResource(I18nR.string.hc_more)) }
                TelosDropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    DropdownMenuItem(text = { Text(rename) }, onClick = { more = false; onRename() })
                    if (onWallpaper != null) DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.viewer_set_wallpaper)) },
                        onClick = { more = false; onWallpaper() },
                    )
                    DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_select_all)) }, onClick = { more = false; onSelectAll() })
                    DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_share)) }, onClick = { more = false; onShare() })
                    DropdownMenuItem(text = { Text(stringResource(I18nR.string.au21_arch_compress)) }, onClick = { more = false; onCompress() })
                    if (onEncrypt != null) DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_files_encrypt)) }, onClick = { more = false; onEncrypt() })
                    if (onDecrypt != null) DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_files_decrypt)) }, onClick = { more = false; onDecrypt() })
                    if (onOpenAsArchive != null) DropdownMenuItem(text = { Text(stringResource(I18nR.string.au22_files_open_as_archive)) }, onClick = { more = false; onOpenAsArchive() })
                    if (onInstallWork != null) DropdownMenuItem(text = { Text(stringResource(I18nR.string.work_install_action)) }, onClick = { more = false; onInstallWork() })
                    if (compact) {
                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_copy)) }, onClick = { more = false; onCopy() })
                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_cut)) }, onClick = { more = false; onCut() })
                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_delete)) }, onClick = { more = false; onDelete() })
                    }
                    if (single != null) {
                        if (onPreview != null) DropdownMenuItem(text = { Text(stringResource(I18nR.string.typo_preview_short2)) }, onClick = { more = false; onPreview() })
                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_properties)) }, onClick = { more = false; onProperties() })
                        if (single.isDir) DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_add_to_favorites)) }, onClick = { more = false; onBookmark() })
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit, onFilters: () -> Unit) {
    TopAppBar(
        title = {
            de.mm20.launcher2.ui.component.TelosSearchBar(
                value = query, onValueChange = onQuery,
                placeholder = stringResource(I18nR.string.hc_search_in_this_folder),
                autoFocus = true,
                variant = de.mm20.launcher2.ui.component.TelosSearchVariant.Compact,
            )
        },
        navigationIcon = { IconButton(onClick = onClose) { Icon(painterResource(Icons.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back)) } },
        actions = { IconButton(onClick = onFilters) { Icon(painterResource(Icons.tune_24px), contentDescription = stringResource(I18nR.string.telos_files_search_filters)) } },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
        ),
    )
}

@Composable
internal fun Breadcrumbs(vm: FilesViewModel, onGo: (String?) -> Unit) {
    val p = vm.path ?: return
    val inArchive = ArchivePath.isArchive(p)
    val inVault = de.mm20.launcher2.services.files.vault.VaultPath.isVault(p)
    val remote = RemotePath.isRemote(p)
    val volume = if (!vm.rootMode && !remote && !inArchive && !inVault) vm.volumes.firstOrNull { p == it.path || p.startsWith(it.path + "/") } else null
    val base = if (remote) "rem://" + RemotePath.idOf(p) else if (inArchive) ArchivePath.build(ArchivePath.archiveOf(p), "/").trimEnd('/') else if (inVault) de.mm20.launcher2.services.files.vault.VaultPath.build(de.mm20.launcher2.services.files.vault.VaultPath.vaultOf(p), "/").trimEnd('/') else volume?.path ?: "/"
    val homeLabel = stringResource(I18nR.string.hf_files_home)
    val storageLabel = stringResource(I18nR.string.hc_storage)
    val crumbs = buildList<Pair<String, String?>> {
        add(homeLabel to null)
        add((if (remote) vm.connectionName(p) ?: storageLabel else if (inArchive) nameOf(ArchivePath.archiveOf(p)) else if (inVault) nameOf(de.mm20.launcher2.services.files.vault.VaultPath.vaultOf(p)) else volume?.name?.substringBefore(" (") ?: "/") to base)
        var acc = base
        val rest = if (remote) RemotePath.innerOf(p) else if (inArchive) ArchivePath.innerOf(p) else if (inVault) de.mm20.launcher2.services.files.vault.VaultPath.innerOf(p) else p.removePrefix(base)
        rest.trim('/').split('/').filter { it.isNotEmpty() }.forEach { seg -> acc = joinPath(acc, seg); add(seg to acc) }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(p) { scroll.animateScrollTo(scroll.maxValue) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        crumbs.forEachIndexed { i, (label, target) ->
            val last = i == crumbs.lastIndex
            Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = if (last) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable(enabled = !last, role = androidx.compose.ui.semantics.Role.Button) { onGo(target) },
            ) {
                Text(
                    label, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), maxLines = 1,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (last) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!last) Icon(painterResource(Icons.arrow_right_24px), contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun TaskBar(task: TaskState) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp, 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(task.title + "…", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { task.cancel.cancelled = true }) { Text(stringResource(I18nR.string.hc_cancel)) }
            }
            if (task.progress != null) LinearProgressIndicator(progress = { task.progress }, Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun PasteBar(count: Int, cut: Boolean, onPaste: () -> Unit, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (cut) stringResource(I18nR.string.hf_files_paste_to_move, count) else stringResource(I18nR.string.hf_files_paste_to_copy, count), Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.titleSmall,
            )
            TextButton(onClick = onCancel) { Text(stringResource(I18nR.string.hc_cancel)) }
            Button(onClick = onPaste) { Text(if (cut) stringResource(I18nR.string.hf_files_move_here) else stringResource(I18nR.string.hf_files_paste_here)) }
        }
    }
}

@Composable
internal fun RootBanner() {
    Surface(color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Icons.terminal_24px), contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
            Text(
                stringResource(I18nR.string.hc_system_files_changes_here_can_break_the), Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

// ---------------------------------------------------------------- pages

@Composable
internal fun AccessGate(onAllow: () -> Unit) {
    val backStack = LocalBackStack.current
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(88.dp).clip(CircleShape).background(FileKind.Folder.color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(Icons.folder_24px), contentDescription = null, tint = FileKind.Folder.color, modifier = Modifier.size(44.dp))
            }
            Text(stringResource(I18nR.string.hc_telos_files), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
            Text(
                stringResource(I18nR.string.hc_to_show_and_manage_the_files_on_your_pho),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            Button(onClick = onAllow) { Text(stringResource(I18nR.string.hc_allow_access)) }
            TextButton(onClick = { backStack.removeLastOrNull() }) { Text(stringResource(I18nR.string.hc_not_now)) }
        }
    }
}

@Composable
internal fun EmptyPage(text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(painterResource(Icons.folder_24px), contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(56.dp))
        Text(text, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ErrorPage(error: String, rootMode: Boolean, retrying: Boolean, onRetry: () -> Unit, onRoot: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(Icons.lock_24px), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
        Text(error, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onRetry, enabled = !retrying) { Text(stringResource(I18nR.string.hc_retry)) }
        if (retrying) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!rootMode) TextButton(onClick = onRoot, enabled = !retrying) { Text(stringResource(I18nR.string.hc_open_with_root_explorer)) }
    }
}

@Composable
internal fun HomePage(vm: FilesViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { vm.refreshVolumes() }
    val profilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val type = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { context.startActivity(Intent.createChooser(intent, null)) }
                .onFailure { android.widget.Toast.makeText(context, I18nR.string.au20_viewer_open_failed, android.widget.Toast.LENGTH_SHORT).show() }
        }
    }
    val lblDownloads = stringResource(I18nR.string.hf_files_dir_downloads)
    val lblCamera = stringResource(I18nR.string.hf_files_dir_camera)
    val lblPictures = stringResource(I18nR.string.hf_files_dir_pictures)
    val lblMusic = stringResource(I18nR.string.hf_files_dir_music)
    val lblMovies = stringResource(I18nR.string.hf_files_dir_movies)
    val lblDocuments = stringResource(I18nR.string.hf_files_dir_documents)
    val shortcuts = remember(lblDownloads) {
        listOf(
            lblDownloads to Environment.DIRECTORY_DOWNLOADS, lblCamera to Environment.DIRECTORY_DCIM, lblPictures to Environment.DIRECTORY_PICTURES,
            lblMusic to Environment.DIRECTORY_MUSIC, lblMovies to Environment.DIRECTORY_MOVIES, lblDocuments to Environment.DIRECTORY_DOCUMENTS,
        ).map { (label, dir) -> label to Environment.getExternalStoragePublicDirectory(dir).path }
    }
    val colors = listOf(FileKind.Archive.color, FileKind.Image.color, FileKind.Video.color, FileKind.Audio.color, FileKind.Document.color, FileKind.Apk.color)
    val icons = listOf(Icons.download_24px, Icons.photo_24px, Icons.photo_24px, Icons.music_note_24px, Icons.videocam_24px, Icons.description_24px)
    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle(stringResource(I18nR.string.hc_storage)) }
        items(vm.volumes, key = { it.path }) { v -> StorageCard(v) { vm.open(v.path) } }
        items(vm.managedProfiles, key = { it.userId }) { p -> 
            ManagedProfileCard(p, onUnlock = { vm.refreshVolumes() }, onOpen = {
                scope.launch {
                    if (vm.canBrowseProfile(p.storagePath)) vm.open(p.storagePath)
                    else {
                        android.widget.Toast.makeText(context, I18nR.string.file_work_picker_hint, android.widget.Toast.LENGTH_LONG).show()
                        runCatching { profilePicker.launch(arrayOf("*/*")) }
                            .onFailure { android.widget.Toast.makeText(context, I18nR.string.au20_viewer_open_failed, android.widget.Toast.LENGTH_SHORT).show() }
                    }
                }
            })
        }
        item { SectionTitle(stringResource(I18nR.string.hf_files_quick_access)) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shortcuts.chunked(3).forEachIndexed { row, chunk ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        chunk.forEachIndexed { col, (label, path) ->
                            val i = row * 3 + col
                            Column(
                                Modifier.weight(1f).clip(MaterialTheme.shapes.large).background(colors[i].copy(alpha = 0.14f))
                                    .clickable { if (File(path).exists() || File(path).mkdirs()) vm.open(path) }.padding(vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(painterResource(icons[i]), contentDescription = null, tint = colors[i], modifier = Modifier.size(30.dp))
                                Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
        if (vm.bookmarks.isNotEmpty()) {
            item { SectionTitle(stringResource(I18nR.string.hc_favorites)) }
            items(vm.bookmarks, key = { "b$it" }) { b ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable { vm.open(b) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TypeTile(FileKind.Folder, null, false)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(nameOf(b), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(b, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { vm.toggleBookmark(b) }) { Icon(painterResource(Icons.close_20px), contentDescription = stringResource(I18nR.string.hc_remove)) }
                }
            }
        }
        if (vm.connections.isNotEmpty()) {
            item { SectionTitle(stringResource(I18nR.string.hc_network_and_cloud)) }
            items(vm.connections, key = { "c" + it.id }) { c ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable { vm.open(RemotePath.build(c.id, "/")) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.tertiaryContainer), contentAlignment = Alignment.Center) {
                        Icon(painterResource(if (c.type.cloud) Icons.cloud_20px else Icons.storage_24px), contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val space = vm.remoteSpaces[c.id]
                        Text(
                            if (space != null && space.total > 0) stringResource(I18nR.string.au_files_free_of, formatSize(space.free), formatSize(space.total))
                            else c.type.label,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item { SectionTitle(stringResource(I18nR.string.hc_tools)) }
        item {
            Card(
                onClick = { vm.open("/") }, enabled = vm.rootMode,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = if (vm.rootMode) 1f else 0.4f)),
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Icons.terminal_24px), contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                    Column(Modifier.padding(start = 16.dp).weight(1f)) {
                        Text(stringResource(I18nR.string.hc_root_file_system), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                        Text(
                            if (vm.rootMode) stringResource(I18nR.string.hf_files_root_on_hint) else stringResource(I18nR.string.hf_files_root_off_hint),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
}

@Composable
internal fun ManagedProfileCard(p: de.mm20.launcher2.files.ManagedProfile, onUnlock: () -> Unit, onOpen: () -> Unit) {
    val context = LocalContext.current
    val typeName = when (p.type) {
        de.mm20.launcher2.files.ManagedProfile.ProfileType.Work -> "WORK"
        de.mm20.launcher2.files.ManagedProfile.ProfileType.DualApps -> "DUAL APPS"
        de.mm20.launcher2.files.ManagedProfile.ProfileType.PrivateSpace -> "PRIVATE"
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable {
            if (p.isLocked) {
                de.mm20.launcher2.files.WorkProfileStorageManager(context).unlockProfile(p.userHandle)
                onUnlock()
            } else {
                onOpen()
            }
        }.padding(vertical = 4.dp).telosTechCard(borderColor = if (p.isLocked) MaterialTheme.colorScheme.error else telosAccentFor(1), shape = MaterialTheme.shapes.extraLarge),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = virtualAppElevated())
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                Icon(painterResource(if (p.isLocked) BaseR.drawable.lock_24px else BaseR.drawable.lock_open_20px), contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("$typeName (User ${p.userId})", style = MaterialTheme.typography.titleMedium)
                Text(if (p.isLocked) stringResource(I18nR.string.profile_locked_hint) else stringResource(I18nR.string.profile_unlocked_hint), style = MaterialTheme.typography.bodySmall, color = if (p.isLocked) MaterialTheme.colorScheme.error else telosAccentFor(1))
            }
        }
    }
}

@Composable
internal fun StorageCard(v: StorageVolume, onClick: () -> Unit) {
    val used = (v.total - v.free).coerceAtLeast(0)
    val fraction = if (v.total > 0) used.toFloat() / v.total else 0f
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(containerColor = virtualAppElevated()),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(painterResource(Icons.storage_24px), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(v.name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(I18nR.string.au_files_free_of, formatSize(v.free), formatSize(v.total)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            LinearProgressIndicator(progress = { fraction }, Modifier.fillMaxWidth().padding(top = 14.dp).height(8.dp).clip(MaterialTheme.shapes.extraSmall))
        }
    }
}

@Composable
internal fun StorageDrawer(vm: FilesViewModel, onGo: (String?) -> Unit, onRoot: () -> Unit, onManage: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text(stringResource(I18nR.string.hc_telos_files), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp))
        DrawerItem(Icons.home_24px, stringResource(I18nR.string.hf_files_home), null, vm.path == null) { onGo(null) }
        Text(stringResource(I18nR.string.hc_storage), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp))
        vm.volumes.forEach { v ->
            DrawerItem(Icons.storage_24px, v.name, stringResource(I18nR.string.au_files_free, formatSize(v.free)), vm.path?.startsWith(v.path) == true && !vm.rootMode) { onGo(v.path) }
        }
        if (vm.bookmarks.isNotEmpty()) {
            Text(stringResource(I18nR.string.hc_favorites), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp))
            vm.bookmarks.forEach { b -> DrawerItem(Icons.star_24px_filled, nameOf(b), null, vm.path == b) { onGo(b) } }
        }
        Text(stringResource(I18nR.string.hc_network_and_cloud), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp))
        vm.connections.forEach { c ->
            DrawerItem(
                if (c.type.cloud) Icons.cloud_20px else Icons.storage_24px,
                c.name,
                vm.remoteSpaces[c.id]?.let { if (it.total > 0) stringResource(I18nR.string.au_files_free_of, formatSize(it.free), formatSize(it.total)) else c.type.label } ?: c.type.label,
                vm.path?.startsWith("rem://" + c.id) == true,
            ) { onGo(RemotePath.build(c.id, "/")) }
        }
        DrawerItem(Icons.add_24px, stringResource(I18nR.string.hf_files_add_or_manage), null, false, onManage)
        Text(stringResource(I18nR.string.hc_tools), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp))
        DrawerItem(Icons.terminal_24px, if (vm.shizukuMode) stringResource(I18nR.string.telos_files_shizuku) else if (vm.rootMode) stringResource(I18nR.string.hf_files_root_explorer_on) else stringResource(I18nR.string.hc_root_explorer), if (vm.rootMode) stringResource(I18nR.string.hf_files_tap_to_turn_off) else stringResource(I18nR.string.hf_files_needs_root), vm.rootMode, onRoot)
        if (vm.rootMode) {
            DrawerItem(Icons.folder_24px, stringResource(I18nR.string.hf_files_root_fs), stringResource(I18nR.string.hf_files_system_files), vm.path == "/") { onGo("/") }
            if (!vm.shizukuMode) DrawerItem(Icons.lock_24px, stringResource(I18nR.string.hf_files_system_writable), stringResource(I18nR.string.hf_files_careful), false) { vm.remount("/system", true) }
            if (!vm.shizukuMode) DrawerItem(Icons.lock_open_20px, stringResource(I18nR.string.hf_files_system_readonly), null, false) { vm.remount("/system", false) }
        }
    }
}

@Composable
internal fun DrawerItem(icon: Int, label: String, sub: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp))
        Column(Modifier.padding(start = 16.dp)) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- file items

/** The rounded square with the type icon, or a thumbnail for pictures, with a check mark when selected. */
@Composable
internal fun TypeTile(kind: FileKind, thumbnail: String?, selected: Boolean, size: androidx.compose.ui.unit.Dp = 44.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 3.4f))
            .background(if (selected) MaterialTheme.colorScheme.primary else kind.color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            selected -> Icon(painterResource(Icons.check_24px), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
            thumbnail != null -> AsyncImage(model = File(thumbnail), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Icon(painterResource(kind.icon), contentDescription = null, tint = kind.color, modifier = Modifier.size(size / 2))
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun FileRow(e: FsEntry, selected: Boolean, rootMode: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
            .clickable(onClick = onClick).semantics { this.onLongClick(action = { onLongClick(); true }) }
            .padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeTile(e.kind, if (e.kind == FileKind.Image && e.extension != "svg" && !RemotePath.isRemote(e.path) && !ArchivePath.isArchive(e.path) && !de.mm20.launcher2.services.files.vault.VaultPath.isVault(e.path)) e.path else null, selected)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            val detail = listOfNotNull(
                if (!e.isDir && e.size >= 0) formatSize(e.size) else null,
                formatDate(e.modified).ifEmpty { null },
                if (rootMode && e.permissions.isNotEmpty()) e.permissions else null,
            ).joinToString("  ·  ")
            if (detail.isNotEmpty()) Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (e.linkTarget != null) Text("→ ${e.linkTarget}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
    }
}
