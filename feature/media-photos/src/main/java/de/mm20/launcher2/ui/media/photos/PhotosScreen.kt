package de.mm20.launcher2.ui.media.photos
import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.input.pointer.pointerInput
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.AppPermissionSettingsButton
import de.mm20.launcher2.ui.component.AdaptiveNavigationItem
import de.mm20.launcher2.ui.component.openPermissionSettings
import de.mm20.launcher2.ui.component.TelosCyberAppBarTitle
import de.mm20.launcher2.ui.component.TelosCyberSectionLabel
import de.mm20.launcher2.ui.component.rememberVirtualAppBlur
import de.mm20.launcher2.ui.media.LocalViewerLibraryHeader
import de.mm20.launcher2.ui.component.TelosCommandHud
import de.mm20.launcher2.ui.component.TelosHudAction
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import de.mm20.launcher2.ui.component.virtualAppSurface
import androidx.compose.foundation.border
import de.mm20.launcher2.ui.component.dragSelectGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import de.mm20.launcher2.ui.common.share.ShareActions
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import coil.compose.AsyncImage
import de.mm20.launcher2.comms.media.windowAround
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data object PhotosRoute : NavKey

data class PhotoItem(
    val uri: Uri,
    val name: String,
    val folder: String,
    val taken: Long,
    val mime: String = "image/*",
) {
    val isVideo: Boolean get() = mime.startsWith("video/")
    val isGif: Boolean get() = mime.equals("image/gif", true) || name.endsWith(".gif", true)
}

private enum class MediaKind { All, Images, Video, Gif }

class PhotosViewModel : ViewModel() {
    private val _items = MutableStateFlow<List<PhotoItem>>(emptyList())
    val items: StateFlow<List<PhotoItem>> = _items
    private val _scanFailed = MutableStateFlow(false)
    val scanFailed: StateFlow<Boolean> = _scanFailed
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading
    private var loadJob: kotlinx.coroutines.Job? = null

    fun clear() {
        loadJob?.cancel()
        _items.value = emptyList()
        _scanFailed.value = false
        _loading.value = false
    }

    fun load(context: Context) {
        loadJob?.cancel()
        val app = context.applicationContext
        loadJob = viewModelScope.launch {
            _loading.value = true
            _scanFailed.value = false
            try {
                _items.value = withContext(Dispatchers.IO) { query(app) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _scanFailed.value = true
            } finally {
                if (kotlinx.coroutines.currentCoroutineContext().isActive) _loading.value = false
            }
        }
    }

    private fun query(context: Context): List<PhotoItem> {
        val out = ArrayList<PhotoItem>()
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATE_TAKEN,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
        )
        val sel = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        val cursor = context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                sel,
                args,
                "${MediaStore.Files.FileColumns.DATE_ADDED} DESC",
            ) ?: error("MediaStore returned no photos cursor")
            cursor.use { c ->
                while (c.moveToNext()) {
                    val mime = c.getString(5).orEmpty()
                    val mediaType = c.getInt(6)
                    val base = if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val taken = c.getLong(3).takeIf { it > 0 } ?: (c.getLong(4) * 1000)
                    out += PhotoItem(
                        uri = ContentUris.withAppendedId(base, c.getLong(0)),
                        name = c.getString(1).orEmpty(),
                        folder = c.getString(2).orEmpty(),
                        taken = taken,
                        mime = mime.ifBlank { if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) "video/*" else "image/*" },
                    )
                }
            }
        return out
    }
}

internal suspend fun openViewer(context: Context, fullList: List<PhotoItem>, fullIndex: Int) {
    val session = withContext(Dispatchers.IO) { runCatching { PhotoViewerSession.store(context, fullList, fullIndex) }.getOrNull() }
    // thousands of pictures do not fit through an Intent (Binder limit): the viewer gets the ones around the chosen picture
    val (list, index) = fullList.windowAround(fullIndex)
    context.startActivity(
        Intent(context, PhotoViewerActivity::class.java).apply {
            putStringArrayListExtra(PhotoViewerActivity.EXTRA_URIS, ArrayList(list.map { it.uri.toString() }))
            putExtra(PhotoViewerActivity.EXTRA_INDEX, index)
            putExtra(PhotoViewerSession.EXTRA, session)
        }
    )
}

private data class Album(val name: String, val items: List<PhotoItem>)

/** Whole calendar days between [thenMillis] and [nowMillis] in the local zone; correct across month/year ends. */
internal fun photoDayOffset(nowMillis: Long, thenMillis: Long): Long {
    fun epochDay(millis: Long): Long {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        return java.time.LocalDate.of(
            c.get(java.util.Calendar.YEAR),
            c.get(java.util.Calendar.MONTH) + 1,
            c.get(java.util.Calendar.DAY_OF_MONTH),
        ).toEpochDay()
    }
    return epochDay(nowMillis) - epochDay(thenMillis)
}

private fun dayLabel(context: Context, millis: Long): String {
    val now = java.util.Calendar.getInstance()
    val then = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    val sameYear = now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR)
    val dayDiff = photoDayOffset(now.timeInMillis, millis)
    return when {
        dayDiff == 0L -> context.getString(I18nR.string.hc_today)
        dayDiff == 1L -> context.getString(I18nR.string.au_viewer_yesterday)
        else -> java.text.SimpleDateFormat(if (sameYear) "EEE, d MMM" else "d MMM yyyy", java.util.Locale.getDefault())
            .format(java.util.Date(millis))
    }
}

private fun monthLabel(millis: Long): String =
    java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(millis))

@Composable
private fun Thumb(item: PhotoItem, modifier: Modifier) {
    val context = LocalContext.current
    AsyncImage(
        model = coil.request.ImageRequest.Builder(context).data(item.uri).size(320).crossfade(true).build(),
        contentDescription = item.name,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
/** The photo library. With [embedded] it sits inside Telos Viewer, which draws the status bar space and the tabs. */
fun PhotosScreen(
    embedded: Boolean = false,
    wallpaperPick: Boolean = false,
    onWallpaperPicked: ((PhotoItem) -> Unit)? = null,
) {
    val viewModel: PhotosViewModel = viewModel()
    // the guard of the whole app is set by Telos Viewer
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val scanFailed by viewModel.scanFailed.collectAsStateWithLifecycle()

    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val videoPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else permission
    val requested = remember(permission, videoPermission) {
        (listOf(permission, videoPermission) + if (Build.VERSION.SDK_INT >= 34) listOf(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) else emptyList()).distinct().toTypedArray()
    }
    fun permissions() = requested.map { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var grants by remember { mutableStateOf(permissions()) }
    val hasPermission = grants.any { it }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val current = permissions()
        viewModel.clear()
        grants = current
        if (current.any { it }) viewModel.load(context)
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        val current = permissions()
        if (current != grants || (Build.VERSION.SDK_INT >= 34 && current.last())) viewModel.clear()
        grants = current
        if (current.any { it }) viewModel.load(context) else viewModel.clear()
    }

    var tab by de.mm20.launcher2.ui.component.rememberPersistentUiState("photos.tab", 0)
    val tabHistory = rememberVirtualTabHistory(tab) { tab = it }
    var kind by de.mm20.launcher2.ui.component.rememberPersistentUiState(
        "photos.kind",
        MediaKind.All,
        { it.name },
        { runCatching { MediaKind.valueOf(it) }.getOrNull() },
    )
    var album by remember { mutableStateOf<Album?>(null) }
    var columns by rememberSaveable { mutableIntStateOf(4) }
    var selected by remember { mutableStateOf<Set<Uri>>(emptySet()) }
    var deleteSelected by remember { mutableStateOf(false) }
    val trash: de.mm20.launcher2.comms.files.TelosTrash = org.koin.compose.koinInject()
    val photoGridState = rememberLazyGridState()
    if (deleteSelected && selected.isNotEmpty()) {
        de.mm20.launcher2.ui.trash.UriDeleteDialog(selected.toList(),
            onDeleted = { selected = emptySet(); viewModel.load(context) },
            onDismiss = { deleteSelected = false })
    }
    fun stageSelected(cut: Boolean) {
        val snapshot = selected.toList()
        scope.launch {
            val ok = de.mm20.launcher2.ui.files.SharedFilesClipboard.stage(snapshot, cut, trash)
            if (ok) selected = selected - snapshot.toSet()
            Toast.makeText(context, if (ok) { if (cut) I18nR.string.au_files_cut_hint else I18nR.string.au_files_copied_hint } else I18nR.string.file_selection_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
    val selecting = selected.isNotEmpty()
    androidx.activity.compose.BackHandler(enabled = album != null || selecting) {
        if (selecting) selected = emptySet() else album = null
    }
    val blur = rememberVirtualAppBlur()

    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var wallpaperTagRev by remember { mutableIntStateOf(0) }
    val taggedUris = remember(wallpaperTagRev) { ViewerLibrary.wallpaperUris(context) }
    val filteredItems = remember(items, query, kind, taggedUris, wallpaperPick) {
        val searched = de.mm20.launcher2.comms.search.TelosSearch.filter(items, query) {
            listOf(
                it.name, it.folder, dayLabel(context, it.taken),
                java.text.SimpleDateFormat("d MMMM yyyy MMMM yyyy M/d/yyyy", java.util.Locale.getDefault()).format(java.util.Date(it.taken)),
            )
        }
        val kinded = when (kind) {
            MediaKind.All -> searched
            MediaKind.Images -> searched.filter { !it.isVideo && !it.isGif }
            MediaKind.Video -> searched.filter { it.isVideo }
            MediaKind.Gif -> searched.filter { it.isGif }
        }
        if (wallpaperPick || taggedUris.isNotEmpty()) {
            kinded.sortedByDescending { it.uri.toString() in taggedUris }
        } else kinded
    }

    val albums = remember(filteredItems) {
        filteredItems.groupBy { it.folder }.map { (name, list) -> Album(name.ifBlank { context.getString(I18nR.string.au_viewer_other) }, list) }
            .sortedByDescending { it.items.size }
    }
    val shown = remember(album, filteredItems) {
        val a = album
        if (a != null) { val keep = filteredItems.toSet(); a.items.filter { it in keep } } else filteredItems
    }
    val byMonth = remember(shown) { shown.groupBy { monthLabel(it.taken) } }
    val favUris = remember(shown) { ViewerLibrary.favorites(context) }
    val stories = remember(shown, favUris) {
        listOfNotNull(
            shown.take(12).takeIf { it.isNotEmpty() }?.let { Album(context.getString(I18nR.string.viewer_story_recents), it) },
            shown.filter { it.folder.contains("screenshot", true) }.takeIf { it.isNotEmpty() }
                ?.let { Album(context.getString(I18nR.string.viewer_story_screenshots), it) },
            shown.filter { it.uri.toString() in favUris }.takeIf { it.isNotEmpty() }
                ?.let { Album(context.getString(I18nR.string.viewer_story_favorites), it) },
        )
    }

    androidx.compose.material3.Scaffold(
        // The Viewer host already applies its window insets; adding them again here creates a gap.
        contentWindowInsets = if (embedded) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        containerColor = virtualAppSurface(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        bottomBar = {
            if (selecting) {
                de.mm20.launcher2.ui.component.FileSelectionBar(
                    count = selected.size,
                    onCut = { stageSelected(true) }, onCopy = { stageSelected(false) },
                    onDelete = { deleteSelected = true },
                    onShare = {
                        val selectedUris = selected.toList()
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { ShareActions.shareUris(context, selectedUris) }
                            if (!ok) Toast.makeText(context, I18nR.string.au20_viewer_share_failed, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onClose = { selected = emptySet() },
                    extra = {
                        IconButton(onClick = {
                            selected.forEach { ViewerLibrary.toggleWallpaper(context, it) }
                            wallpaperTagRev++
                            selected = emptySet()
                        }) { Icon(painterResource(BaseR.drawable.wallpaper_24px), stringResource(I18nR.string.viewer_add_to_wallpapers)) }
                    },
                )
            } else if (album == null) {
                ViewerPillBar(blur, navigation = true) {
                    AdaptiveNavigationItem(
                        selected = tab == 0,
                        onClick = { tabHistory.select(0) },
                        icon = { Icon(painterResource(BaseR.drawable.photo_24px), contentDescription = null) },
                        label = { Text(stringResource(I18nR.string.hc_photos)) },
                    )
                    AdaptiveNavigationItem(
                        selected = tab == 1,
                        onClick = { tabHistory.select(1) },
                        icon = { Icon(painterResource(BaseR.drawable.crop_square_24px), contentDescription = null) },
                        label = { Text(stringResource(I18nR.string.hc_albums)) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val viewerHeader = LocalViewerLibraryHeader.current
            if (viewerHeader != null) {
                val backFromAlbum: (() -> Unit)? = if (album != null) ({ album = null }) else null
                viewerHeader(
                    album?.name ?: stringResource(I18nR.string.hc_photos),
                    stringResource(I18nR.string.au_viewer_items, shown.size),
                    backFromAlbum,
                ) { }
            } else {
                Row(
                    Modifier.fillMaxWidth().then(if (embedded) Modifier else Modifier.statusBarsPadding()).padding(start = 20.dp, end = 12.dp, top = if (embedded) 0.dp else 12.dp, bottom = if (embedded) 0.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (album != null) {
                        IconButton(onClick = { album = null }) {
                            Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back))
                        }
                    }
                    if (!embedded || album != null) {
                        TelosCyberAppBarTitle(
                            title = album?.name ?: stringResource(I18nR.string.hc_photos),
                            status = stringResource(I18nR.string.au_viewer_items, shown.size),
                            statusColor = telosAccentFor(0),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Box(Modifier.weight(1f)) {
                            TelosCyberSectionLabel(
                                text = stringResource(I18nR.string.au_viewer_items, shown.size),
                                accent = telosAccentFor(0),
                            )
                        }
                    }
                }
            }

            if (hasPermission && items.isNotEmpty()) {
                TelosCommandHud(
                    actions = listOf(
                        TelosHudAction("all", BaseR.drawable.apps_24px, stringResource(I18nR.string.photos_filter_all), kind == MediaKind.All && tab == 0) { kind = MediaKind.All; tabHistory.select(0) },
                        TelosHudAction("images", BaseR.drawable.photo_24px, stringResource(I18nR.string.photos_filter_images), kind == MediaKind.Images) { kind = MediaKind.Images; tabHistory.select(0) },
                        TelosHudAction("video", BaseR.drawable.videocam_24px, stringResource(I18nR.string.photos_filter_video), kind == MediaKind.Video) { kind = MediaKind.Video; tabHistory.select(0) },
                        TelosHudAction("gif", BaseR.drawable.movie_24px, stringResource(I18nR.string.photos_filter_gif), kind == MediaKind.Gif) { kind = MediaKind.Gif; tabHistory.select(0) },
                        TelosHudAction("folders", BaseR.drawable.folder_24px, stringResource(I18nR.string.photos_filter_folders), tab == 1 && album == null) { tabHistory.select(1); album = null },
                    ),
                    searchQuery = query,
                    onSearchQueryChange = { query = it },
                    searchPlaceholder = stringResource(I18nR.string.tsm_search_photos),
                    pinnedActionsKey = "viewer-photos",
                )
            }
            if (hasPermission && scanFailed) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(I18nR.string.hc_failed_try_again), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { viewModel.load(context) }) { Text(stringResource(I18nR.string.hc_retry)) }
                }
            }
            if (hasPermission && loading) LinearProgressIndicator(
                Modifier.fillMaxWidth().semantics { contentDescription = context.getString(I18nR.string.mrec_photos_loading) },
            )
            if (hasPermission && !loading && !scanFailed && query.isNotBlank() && shown.isEmpty()) {
                de.mm20.launcher2.ui.component.SearchEmptyState(query, onClear = { query = "" })
            } else if (hasPermission && !loading && !scanFailed && shown.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        painterResource(BaseR.drawable.photo_24px),
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(if (items.isEmpty()) I18nR.string.mrec_photos_empty_title else I18nR.string.mrec_photos_filter_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Text(
                        stringResource(if (items.isEmpty()) I18nR.string.mrec_photos_empty_text else I18nR.string.mrec_photos_filter_empty_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (items.isNotEmpty()) {
                        Button(
                            onClick = { kind = MediaKind.All; album = null; tabHistory.select(0) },
                            modifier = Modifier.padding(top = 16.dp),
                        ) { Text(stringResource(I18nR.string.mrec_show_all)) }
                    }
                    TextButton(onClick = { viewModel.load(context) }) {
                        Text(stringResource(I18nR.string.mrec_refresh))
                    }
                }
            } else if (!hasPermission) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(I18nR.string.hc_allow_access_to_your_photos), style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = { launcher.launch(requested) },
                        modifier = Modifier.padding(top = 16.dp),
                    ) { Text(stringResource(I18nR.string.hc_allow)) }
                    AppPermissionSettingsButton { context.openPermissionSettings() }
                }
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val albumCols = AdaptiveLayoutPolicy.thumbnailGridColumns(maxWidth.value, 4)
                    val photoCols = AdaptiveLayoutPolicy.thumbnailGridColumns(maxWidth.value, columns)
                    val compactH = AdaptiveLayoutPolicy.isCompactHeight(maxHeight.value)
                    if (tab == 1 && album == null) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(albumCols),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(albums, key = { it.items.first().uri.toString() }) { a ->
                        Column(Modifier.clickable(onClickLabel = a.name, role = Role.Button) { album = a }) {
                            Thumb(
                                a.items.first(),
                                Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large),
                            )
                            Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
                            Text(
                                stringResource(I18nR.string.au_viewer_items, a.items.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            } else {
                if (!compactH && album == null && stories.isNotEmpty() && tab == 0) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(stories, key = { it.name }) { s ->
                            Column(Modifier.width(88.dp).clickable(onClickLabel = s.name, role = Role.Button) { album = s }) {
                                Thumb(
                                    s.items.first(),
                                    Modifier.size(88.dp).clip(MaterialTheme.shapes.large),
                                )
                                Text(
                                    s.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
                LazyVerticalGrid(
                    state = photoGridState,
                    columns = GridCells.Fixed(photoCols),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize().dragSelectGrid(photoGridState, shown.map { it.uri.toString() }) { paths ->
                        selected = selected + paths.map(Uri::parse)
                    }.pointerInput(photoCols) {
                        detectTransformGestures { _, _, zoom, _ ->
                            val maxCols = AdaptiveLayoutPolicy.thumbnailGridColumns(maxWidth.value, 5)
                            if (zoom > 1.08f) columns = (columns - 1).coerceIn(3, maxCols)
                            else if (zoom < 0.92f) columns = (columns + 1).coerceIn(3, maxCols)
                        }
                    },
                ) {
                    byMonth.forEach { (month, list) ->
                        item(key = "month:$month", span = { GridItemSpan(maxLineSpan) }) {
                            TelosCyberSectionLabel(
                                text = month,
                                accent = telosAccentFor(0),
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
                            )
                        }
                        items(list.size, key = { list[it].uri.toString() }) { i ->
                            val item = list[i]
                            val on = item.uri in selected
                            Box {
                                Thumb(
                                    item,
                                    Modifier
                                        .aspectRatio(1f)
                                        .then(
                                            if (on) Modifier.border(1.5.dp, telosAccentFor(0))
                                            else Modifier
                                        )
                                        .semantics {
                                            this.selected = on
                                            onLongClick(label = context.getString(I18nR.string.mrec_photo_select), action = { selected = selected + item.uri; true })
                                        }
                                        .clickable(
                                            onClickLabel = context.getString(
                                                if (selecting) I18nR.string.mrec_photo_toggle_selection else I18nR.string.mrec_photo_open,
                                            ),
                                            role = Role.Button,
                                            onClick = {
                                            if (selecting) {
                                                selected = if (on) selected - item.uri else selected + item.uri
                                            } else if (wallpaperPick && onWallpaperPicked != null) {
                                                onWallpaperPicked(item)
                                            } else scope.launch { openViewer(context, shown, shown.indexOf(item)) }
                                            },
                                        ),
                                )
                                if (item.isVideo) {
                                    Icon(
                                        painterResource(BaseR.drawable.play_arrow_24px),
                                        contentDescription = stringResource(I18nR.string.mrec_video_item),
                                        tint = androidx.compose.ui.graphics.Color.White,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                                    )
                                }
                                if (on) {
                                    Box(
                                        Modifier.matchParentSize().background(
                                            telosAccentFor(0).copy(alpha = 0.22f),
                                        ),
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
