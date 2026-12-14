package de.mm20.launcher2.ui.media.music

import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.app.Activity
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import de.mm20.launcher2.comms.media.TagEditor
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat

import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import de.mm20.launcher2.ui.common.share.ShareActions
import de.mm20.launcher2.ui.common.share.ShareMenuItem
import de.mm20.launcher2.ui.component.FileSelectionBar
import de.mm20.launcher2.ui.component.dragSelectList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.navigation3.runtime.NavKey
import coil.compose.AsyncImage
import de.mm20.launcher2.comms.media.MusicTrack
import de.mm20.launcher2.comms.media.MusicTagRecovery
import de.mm20.launcher2.comms.search.GreekText
import de.mm20.launcher2.ui.R
import kotlinx.serialization.Serializable

@Serializable
data object MusicRoute : NavKey

/** A group of tracks shown on its own page (an album or an artist) */
internal data class TrackGroup(val title: String, val subtitle: String, val tracks: List<MusicTrack>)

private data class EditingMusicTags(val target: android.net.Uri, val tags: TagEditor.Tags)

@Composable
fun MusicScreen(
    /** Telos Media: open the full player (asked by its mini player) */
    openNowPlaying: Boolean = false,
    onOpenNowPlayingConsumed: () -> Unit = {},
    onNowPlayingOpenChange: (Boolean) -> Unit = {},
) {
    val viewModel: MusicViewModel = viewModel()
    val context = LocalContext.current

    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val playing by viewModel.isPlaying.collectAsStateWithLifecycle()

    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    val message by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.connect(context)
        viewModel.refreshTagRecoveries(context)
    }

    val tagRecoveries by viewModel.tagRecoveries.collectAsStateWithLifecycle()
    val exportingRecovery by viewModel.exportingTagRecovery.collectAsStateWithLifecycle()
    var dismissedRecoveries by remember { mutableStateOf(emptySet<String>()) }
    var pendingRecovery by rememberSaveable { mutableStateOf<String?>(null) }
    val recoveryExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/*")) { destination ->
        val name = pendingRecovery
        pendingRecovery = null
        if (destination != null && name != null) viewModel.exportTagRecovery(context, name, destination)
    }
    val recovery = tagRecoveries.firstOrNull { it !in dismissedRecoveries }
    if (recovery != null) {
        AlertDialog(
            onDismissRequest = { dismissedRecoveries = dismissedRecoveries + recovery },
            title = { Text(stringResource(I18nR.string.hc_backup_saved)) },
            text = {
                Column {
                    Text(stringResource(I18nR.string.au_music_tags_failed))
                    Text(MusicTagRecovery.suggestedName(recovery))
                }
            },
            confirmButton = {
                TextButton(enabled = !exportingRecovery, onClick = {
                    pendingRecovery = recovery
                    runCatching { recoveryExporter.launch(MusicTagRecovery.suggestedName(recovery)) }.onFailure {
                        pendingRecovery = null
                        viewModel.reportTagRecoveryExportFailure(context)
                    }
                }) { Text(stringResource(I18nR.string.hc_export_backup)) }
            },
            dismissButton = {
                TextButton(onClick = { dismissedRecoveries = dismissedRecoveries + recovery }) { Text(stringResource(I18nR.string.hc_close)) }
            },
        )
    }

    val history by viewModel.history.collectAsStateWithLifecycle()
    val performanceSettings = koinInject<de.mm20.launcher2.preferences.ui.PerformanceSettings>()
    val reduceFlow = remember(performanceSettings) { performanceSettings.reduceAnimations }
    val reduceAnimations by reduceFlow.collectAsState(false)
    val scope = rememberCoroutineScope()
    val shareFailed = stringResource(I18nR.string.au9_share_failed)
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    fun shareTrack(t: MusicTrack) = shareAudio(context, scope, t.uri, t.title, shareFailed)
    fun shareGroup(g: TrackGroup) {
        val text = (listOf(listOf(g.title, g.subtitle).filter { it.isNotBlank() }.joinToString(" - ")) +
            g.tracks.mapIndexed { i, t -> "${i + 1}. ${t.title}" }).joinToString("\n")
        if (!ShareActions.shareText(context, text, g.title)) Toast.makeText(context, shareFailed, Toast.LENGTH_SHORT).show()
    }
    var tab by de.mm20.launcher2.ui.component.rememberPersistentUiState("music.tab", 0)
    val tabHistory = de.mm20.launcher2.ui.component.rememberVirtualTabHistory(tab) { tab = it }
    var query by rememberSaveable { mutableStateOf("") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var group by remember { mutableStateOf<TrackGroup?>(null) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showNowPlaying) { onNowPlayingOpenChange(showNowPlaying) }
    val commsSettingsEarly = koinInject<de.mm20.launcher2.preferences.comms.CommsSettings>()
    LaunchedEffect(Unit) {
        commsSettingsEarly.mediaMusicSpectrum.collect { de.mm20.launcher2.comms.media.PlaybackSpectrum.setCaptureEnabled(it) }
    }

    LaunchedEffect(openNowPlaying) {
        if (openNowPlaying) {
            showNowPlaying = true
            onOpenNowPlayingConsumed()
        }
    }

    BackHandler(enabled = showNowPlaying) { showNowPlaying = false }
    BackHandler(enabled = !showNowPlaying && group != null) { group = null }

    val filtered = remember(tracks, query) {
        de.mm20.launcher2.comms.search.TelosSearch.filter(tracks, query) { listOf(it.title, it.artist, it.album) }
    }
    val homeTracks = remember(filtered, genre) { if (genre == null) filtered else filtered.filter { it.genre.trim() == genre } }
    val unknownAlbum = stringResource(I18nR.string.au_music_unknown_album)
    val unknownArtist = stringResource(I18nR.string.au_music_unknown_artist)
    val songsFormat = stringResource(I18nR.string.au_music_songs_count)
    val albums = remember(filtered, unknownAlbum) {
        filtered.groupBy { it.albumId }.values
            .map { list -> TrackGroup(list.first().album.ifBlank { unknownAlbum }, list.first().artist, list.sortedBy { it.trackNumber }) }
            .sortedBy { it.title.lowercase() }
    }
    val artists = remember(filtered, unknownArtist, songsFormat) {
        filtered.groupBy { it.artist.ifBlank { unknownArtist } }
            .map { (name, list) -> TrackGroup(name, songsFormat.format(list.size), list.sortedBy { it.title.lowercase() }) }
            .sortedBy { it.title.lowercase() }
    }

    val backStack = de.mm20.launcher2.ui.locals.LocalBackStack.current
    de.mm20.launcher2.ui.media.MediaFrame(
        title = stringResource(I18nR.string.au_music_title),
        subtitle = stringResource(I18nR.string.telos_media_listen),
        askNotifications = true,
        guardKey = "telos_music_app://music",
        actions = {
            if (hasPermission && group == null && !showNowPlaying) de.mm20.launcher2.ui.media.MediaSearchAction(searchExpanded, query.isNotBlank()) {
                if (searchExpanded) query = ""
                searchExpanded = !searchExpanded
            }
            val commsSettings = koinInject<de.mm20.launcher2.preferences.comms.CommsSettings>()
            val spectrumOn by commsSettingsEarly.mediaMusicSpectrum.collectAsState(true)

            IconButton(onClick = {
            commsSettingsEarly.setMediaMusicSpectrum(!spectrumOn)
            de.mm20.launcher2.comms.media.PlaybackSpectrum.setCaptureEnabled(!spectrumOn)
        }) {
            Icon(
                painterResource(BaseR.drawable.bar_chart_24px),
                contentDescription = stringResource(
                    if (spectrumOn) I18nR.string.telos_music_spectrum_on else I18nR.string.telos_music_spectrum_off,
                ),
                tint = if (spectrumOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { backStack.add(de.mm20.launcher2.ui.settings.comms.ScrobbleSettingsRoute) }) {
            Icon(painterResource(BaseR.drawable.settings_24px), contentDescription = stringResource(I18nR.string.hc_scrobbling))
        }
    }) {
    val commsSettings = koinInject<de.mm20.launcher2.preferences.comms.CommsSettings>()
    val settings by commsSettings.snapshot.collectAsStateWithLifecycle(initialValue = null)
    val musicFolder = settings?.mediaMusicFolder.orEmpty()
    val includeHidden = settings?.mediaIncludeHiddenAndNomedia ?: false
    val settingsReady = settings != null
    LaunchedEffect(hasPermission, settingsReady, musicFolder, includeHidden) {
        if (!hasPermission) viewModel.clearLibrary()
        else if (settingsReady) viewModel.loadLibrary(context)
    }

    var showFolderChooser by remember { mutableStateOf(false) }
    var showFirstTimeDialog by remember { mutableStateOf(false) }

    val firstTimeAsked = settings?.mediaMusicFirstTimeAsked
    LaunchedEffect(hasPermission, firstTimeAsked) {
        if (hasPermission && firstTimeAsked == false) showFirstTimeDialog = true
    }

    if (showFirstTimeDialog) {
        AlertDialog(
            onDismissRequest = {
                commsSettings.setMediaMusicFirstTimeAsked(true)
                showFirstTimeDialog = false
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(BaseR.drawable.headphones_24px), contentDescription = null, tint = de.mm20.launcher2.ui.component.TelosCyber.NeonCyan)
                    Spacer(Modifier.width(8.dp))
                    TelosCyberHeading { Text("Telos Music") }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Choose how Telos Music scans your audio files:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Surface(
                        onClick = {
                            commsSettings.setMediaMusicFolder("")
                            commsSettings.setMediaMusicFirstTimeAsked(true)
                            showFirstTimeDialog = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().telosTechCard(
                            de.mm20.launcher2.ui.component.TelosCyber.NeonCyan, RoundedCornerShape(12.dp), 1.dp, 0.6f
                        ),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(BaseR.drawable.folder_24px), contentDescription = null, tint = de.mm20.launcher2.ui.component.TelosCyber.NeonCyan)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Scan Entire Device", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Scan all music files on storage (Default)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            commsSettings.setMediaMusicFirstTimeAsked(true)
                            showFirstTimeDialog = false
                            showFolderChooser = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().telosTechCard(
                            de.mm20.launcher2.ui.component.TelosCyber.NeonGreen, RoundedCornerShape(12.dp), 1.dp, 0.4f
                        ),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(BaseR.drawable.folder_zip_24px), contentDescription = null, tint = de.mm20.launcher2.ui.component.TelosCyber.NeonGreen)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Select Specific Folder", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Limit scan to a specific music directory", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Switch(
                            checked = includeHidden,
                            onCheckedChange = {
                                commsSettings.setMediaIncludeHiddenAndNomedia(it)
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Include hidden & .nomedia", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text("Off by default (excludes .nomedia folders)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    commsSettings.setMediaMusicFirstTimeAsked(true)
                    showFirstTimeDialog = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }

    if (showFolderChooser) {
        var customInput by remember { mutableStateOf(musicFolder) }
        val commonFolders = listOf("Music", "Download", "Audio", "Podcasts", "DCIM", "Documents")
        AlertDialog(
            onDismissRequest = { showFolderChooser = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(BaseR.drawable.folder_24px), contentDescription = null, tint = de.mm20.launcher2.ui.component.TelosCyber.NeonCyan)
                    Spacer(Modifier.width(8.dp))
                    TelosCyberHeading { Text("Music Folder Settings") }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Select a folder to scan for music:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { customInput = it },
                        label = { Text("Folder Path / Name") },
                        placeholder = { Text("e.g. Music or Music/Rock") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text("Common Folders:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    ) {
                        FilterChip(
                            selected = customInput.isBlank(),
                            onClick = { customInput = "" },
                            label = { Text("All Device") },
                        )
                        commonFolders.forEach { f ->
                            FilterChip(
                                selected = customInput.equals(f, ignoreCase = true),
                                onClick = { customInput = f },
                                label = { Text(f) },
                            )
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = includeHidden,
                            onCheckedChange = {
                                commsSettings.setMediaIncludeHiddenAndNomedia(it)
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Include hidden & .nomedia", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text("Default: Off", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    commsSettings.setMediaMusicFolder(customInput.trim())
                    showFolderChooser = false
                }) { Text(stringResource(I18nR.string.hc_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showFolderChooser = false }) { Text(stringResource(I18nR.string.hc_cancel)) }
            },
        )
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (!hasPermission) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(I18nR.string.hc_allow_access_to_your_music_to_build_the), style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = { permissionLauncher.launch(permission) },
                        modifier = Modifier.padding(top = 16.dp),
                    ) { Text(stringResource(I18nR.string.hc_allow)) }
                }
            } else {
                val commsSettings = koinInject<de.mm20.launcher2.preferences.comms.CommsSettings>()
                val spectrumOn by commsSettings.mediaMusicSpectrum.collectAsState(true)
                if (group == null && !showNowPlaying && spectrumOn) {
                    de.mm20.launcher2.ui.media.AudioSpectrumVisualizer(isPlaying = playing, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    de.mm20.launcher2.ui.media.MediaSearchBar(query, { query = it }, stringResource(I18nR.string.tsm_search_music),
                        expanded = searchExpanded, onClose = { query = ""; searchExpanded = false })
                }
                val current = group
                if (current != null) {
                    GroupPage(
                        group = current,
                        currentId = nowPlaying?.mediaId,
                        isPlaying = playing,
                        reduce = reduceAnimations,
                        onBack = { group = null },
                        onShare = { shareGroup(current) },
                        onPlay = { i -> viewModel.play(current.tracks, i) },
                        onShuffle = { viewModel.play(current.tracks.shuffled(), 0) },
                        onShareTrack = { shareTrack(it) },
                        onDeleted = { group = null; viewModel.loadLibrary(context) },
                    )
                } else {
                    CyberTechMusicTabStrip(selectedTab = tab, onTabSelected = { tabHistory.select(it) })
                    when {
                        loading -> MusicHomeSkeleton(reduceAnimations)
                        tracks.isEmpty() -> MusicEmptyState(stringResource(I18nR.string.hc_no_music_found_on_this_device), Modifier.fillMaxSize())
                        filtered.isEmpty() && query.isNotBlank() -> de.mm20.launcher2.ui.component.SearchEmptyState(query)
                        tab == 0 -> MusicHome(
                            allTracks = tracks,
                            tracks = homeTracks,
                            history = history,
                            genre = genre,
                            onGenre = { genre = it },
                            onOpenGroup = { group = it },
                            onShareGroup = { shareGroup(it) },
                            onPlay = { l, i -> viewModel.play(l, i) },
                            unknownAlbum = unknownAlbum,
                            unknownArtist = unknownArtist,
                            songsFormat = songsFormat,
                            reduceAnimations = reduceAnimations,
                        )
                        tab == 1 -> TrackList(filtered, nowPlaying?.mediaId, playing, reduceAnimations, headers = true, onPlay = { i -> viewModel.play(filtered, i) }, onShare = { shareTrack(it) }, onDeleted = { viewModel.loadLibrary(context) })
                        tab == 2 -> LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, 112.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            gridItems(albums, key = { it.tracks.first().albumId }) { album ->
                                Column(Modifier.pressScale(reduceAnimations, onClick = { group = album }, onLongClick = { shareGroup(album) })) {
                                    Cover(album.tracks.first(), Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)))
                                    Text(album.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                                    Text(album.subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        else -> LazyColumn(contentPadding = PaddingValues(bottom = 112.dp), modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(artists, key = { _, a -> a.title }) { _, artist ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().pressScale(reduceAnimations, onClick = { group = artist }, onLongClick = { shareGroup(artist) }).padding(horizontal = 20.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Cover(artist.tracks.first(), Modifier.size(56.dp).clip(CircleShape))
                                    Column(Modifier.padding(start = 16.dp)) {
                                        Text(artist.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(artist.subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        nowPlaying?.let { np ->
            if (de.mm20.launcher2.ui.media.LocalInMediaHub.current) return@let
            val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
            ArtTintedMiniPlayer(
                title = np.title,
                artist = np.artist,
                artUrl = tracks.firstOrNull { it.id.toString() == np.mediaId }?.albumArtUri?.toString() ?: np.artUri?.toString(),
                isPlaying = isPlaying,
                onToggle = { viewModel.togglePlayPause() },
                onNext = { viewModel.next() },
                onClick = { showNowPlaying = true },
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                reduceAnimations = reduceAnimations,
            )
        }

        AnimatedVisibility(
            visible = showNowPlaying && nowPlaying != null,
            enter = if (reduceAnimations) androidx.compose.animation.EnterTransition.None else slideInVertically { it },
            exit = if (reduceAnimations) androidx.compose.animation.ExitTransition.None else slideOutVertically { it },
        ) {
            NowPlayingScreen(viewModel, tracks, reduceAnimations, onClose = { showNowPlaying = false })
        }
    }
    }
}

@Composable
private fun CyberTechMusicTabStrip(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = remember {
        listOf(
            Triple(0, BaseR.drawable.home_24px, I18nR.string.au10_music_tab_home),
            Triple(1, BaseR.drawable.music_note_24px, I18nR.string.au_music_tab_songs),
            Triple(2, BaseR.drawable.music_note_24px, I18nR.string.hc_albums),
            Triple(3, BaseR.drawable.person_24px, I18nR.string.au_music_tab_artists),
        )
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { (index, iconRes, labelRes) ->
            val isSelected = selectedTab == index
            val accent = de.mm20.launcher2.ui.component.TelosCyber.accentFor(index)
            val borderColor = if (isSelected) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            val containerColor = if (isSelected) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
            val shape = RoundedCornerShape(12.dp)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(containerColor)
                    .telosTechCard(
                        borderColor = borderColor,
                        shape = shape,
                        borderWidth = if (isSelected) 1.5.dp else 1.dp,
                        alpha = if (isSelected) 0.9f else 0.4f,
                    )
                    .clickable { onTabSelected(index) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = stringResource(labelRes),
                        modifier = Modifier.size(20.dp),
                        tint = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackList(
    list: List<MusicTrack>,
    currentId: String?,
    isPlaying: Boolean,
    reduce: Boolean,
    headers: Boolean,
    onPlay: (Int) -> Unit,
    onShare: (MusicTrack) -> Unit,
    onDeleted: () -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trash: de.mm20.launcher2.comms.files.TelosTrash = koinInject()
    val listState = rememberLazyListState()
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleting by remember { mutableStateOf(false) }
    val sections = remember(list, headers) {
        if (!headers) null else list.withIndex().groupBy { (_, t) ->
            val c = t.title.trim().firstOrNull()?.uppercaseChar()
            if (c != null && c.isLetter()) c.toString() else "#"
        }
    }
    val shownKeys = remember(list, sections) {
        sections?.values?.flatten()?.map { it.value.uri.toString() } ?: list.map { it.uri.toString() }
    }
    LaunchedEffect(shownKeys) { selected = selected.intersect(shownKeys.toSet()) }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    fun stage(cut: Boolean) {
        val snapshot = selected.toList()
        scope.launch {
            val ok = de.mm20.launcher2.ui.files.SharedFilesClipboard.stage(snapshot.map(android.net.Uri::parse), cut, trash)
            if (ok) selected = selected - snapshot.toSet()
            Toast.makeText(context, if (ok) {
                if (cut) I18nR.string.au_files_cut_hint else I18nR.string.au_files_copied_hint
            } else I18nR.string.file_selection_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
    if (deleting && selected.isNotEmpty()) {
        de.mm20.launcher2.ui.trash.UriDeleteDialog(selected.map(android.net.Uri::parse),
            onDeleted = { selected = emptySet(); onDeleted() }, onDismiss = { deleting = false })
    }
    val miniPlayerInset = if (!de.mm20.launcher2.ui.media.LocalInMediaHub.current && currentId != null) 80.dp else 0.dp
    Column(Modifier.fillMaxSize().padding(bottom = miniPlayerInset)) {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), state = listState,
        modifier = Modifier.weight(1f).dragSelectList(listState, shownKeys) { selected = selected + it }) {
        if (header != null) item(key = "header") { header() }
        if (sections == null) {
            itemsIndexed(list, key = { _, t -> t.uri.toString() }) { index, track ->
                TrackRow(track, index, currentId, isPlaying, reduce, onPlay, onShare, track.uri.toString() in selected, selected.isNotEmpty()) {
                    val key = track.uri.toString(); selected = if (key in selected) selected - key else selected + key
                }
            }
        } else {
            sections.forEach { (letter, entries) ->
                stickyHeader(key = "h_$letter") {
                    Text(
                        letter,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)).padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
                items(entries, key = { it.value.uri.toString() }) { (index, track) ->
                    TrackRow(track, index, currentId, isPlaying, reduce, onPlay, onShare, track.uri.toString() in selected, selected.isNotEmpty()) {
                        val key = track.uri.toString(); selected = if (key in selected) selected - key else selected + key
                    }
                }
            }
        }
    }
    if (selected.isNotEmpty()) FileSelectionBar(
        count = selected.size, onCut = { stage(true) }, onCopy = { stage(false) },
        onDelete = { deleting = true }, onShare = {
            val uris = selected.map(android.net.Uri::parse)
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ShareActions.shareUris(context, uris, "audio/*") }
                if (!ok) Toast.makeText(context, I18nR.string.au9_share_failed, Toast.LENGTH_SHORT).show()
            }
        }, onClose = { selected = emptySet() },
    )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    track: MusicTrack,
    index: Int,
    currentId: String?,
    isPlaying: Boolean,
    reduce: Boolean,
    onPlay: (Int) -> Unit,
    onShare: (MusicTrack) -> Unit,
    selected: Boolean,
    selecting: Boolean,
    onToggleSelected: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val active = currentId != null && track.id.toString() == currentId
    val bg by animateColorAsState(
        if (active || selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(200),
        label = "rowBg",
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp)).background(bg)
            .clickable { if (selecting) onToggleSelected() else onPlay(index) }
            .semantics { this.onLongClick(action = { onToggleSelected(); true }); selectedSemantics = selected }
            .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Cover(track, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
            if (active) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    EqualizerGlyph(Color.White, animate = isPlaying && !reduce)
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = if (active || selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = if (active || selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(formatDuration(track.durationMs), style = MaterialTheme.typography.labelMedium, color = if (active || selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.au10_music_more),
                    tint = if (active || selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(16.dp)) {
                DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.hc_play)) },
                    onClick = { menu = false; onPlay(index) },
                )
                ShareMenuItem(onClick = { menu = false; onShare(track) })
            }
        }
    }
}

/** Album / artist page: hero with large artwork on an artwork-coloured gradient, play and shuffle, track list */
@Composable
private fun GroupPage(
    group: TrackGroup,
    currentId: String?,
    isPlaying: Boolean,
    reduce: Boolean,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onPlay: (Int) -> Unit,
    onShuffle: () -> Unit,
    onShareTrack: (MusicTrack) -> Unit,
    onDeleted: () -> Unit,
) {
    val artUrl = group.tracks.firstOrNull()?.albumArtUri?.toString()
    val tint by rememberArtworkTint(artUrl, MaterialTheme.colorScheme.primary, reduce)
    val surface = MaterialTheme.colorScheme.surface
    TrackList(group.tracks, currentId, isPlaying, reduce, headers = false, onPlay = onPlay, onShare = onShareTrack, onDeleted = onDeleted, header = {
        Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.55f), surface))).padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onShare) {
                    Icon(painterResource(BaseR.drawable.share_24px), contentDescription = stringResource(I18nR.string.menu_share))
                }
            }
            Surface(shape = RoundedCornerShape(24.dp), shadowElevation = 12.dp, color = Color.Transparent, modifier = Modifier.size(220.dp)) {
                ArtOrNote(artUrl, Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)))
            }
            Text(group.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 0.dp).padding(top = 16.dp))
            Text(group.subtitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp))
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onPlay(0) }, shape = CircleShape, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)) {
                    Icon(painterResource(BaseR.drawable.play_arrow_24px), contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(I18nR.string.hc_play))
                }
                FilledTonalButton(onClick = onShuffle, shape = CircleShape, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)) {
                    Icon(painterResource(BaseR.drawable.shuffle_24px), contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(I18nR.string.hc_shuffle))
                }
            }
        }
    })
}

/** Shares the audio file behind [uri] (a copy in cache/share) */
internal fun shareAudio(context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope, uri: android.net.Uri?, title: String, failedText: String) {
    if (uri == null) return
    scope.launch {
        val ok = withContext(Dispatchers.IO) {
            val mime = context.contentResolver.getType(uri) ?: "audio/*"
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "audio"
            ShareActions.shareFile(context, uri, mime, "${title.ifBlank { "audio" }}.$ext")
        }
        if (!ok) Toast.makeText(context, failedText, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun Cover(track: MusicTrack, modifier: Modifier) = ArtOrNote(track.albumArtUri.toString(), modifier)

@Composable
internal fun ArtOrNote(url: String?, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        Icon(painterResource(BaseR.drawable.music_note_24px), contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, modifier = Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NowPlayingScreen(viewModel: MusicViewModel, library: List<MusicTrack>, reduceAnimations: Boolean, onClose: () -> Unit) {
    val np by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val position by viewModel.positionMs.collectAsStateWithLifecycle()
    val shuffle by viewModel.shuffle.collectAsStateWithLifecycle()
    val repeat by viewModel.repeatMode.collectAsStateWithLifecycle()
    val current = np ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<EditingMusicTags?>(null) }
    val writeSession = viewModel.tagWriteSession
    fun performWrite(write: MusicTagWrite) {
        val target = android.net.Uri.parse(write.target)
        when (write) {
            is MusicTagWrite.Tags -> viewModel.saveTags(context, target, write.tags)
            is MusicTagWrite.Cover -> viewModel.saveCover(context, target, android.net.Uri.parse(write.image))
        }
    }
    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        writeSession.finishPermission(result.resultCode == Activity.RESULT_OK)?.let(::performWrite)
    }
    fun requestWrite(write: MusicTagWrite) {
        if (Build.VERSION.SDK_INT >= 30) {
            writeSession.beginPermission(write)
            runCatching {
                val request = MediaStore.createWriteRequest(context.contentResolver, listOf(android.net.Uri.parse(write.target)))
                writeLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            }.onFailure {
                writeSession.finishPermission(false)
                viewModel.reportTagWriteFailure(write, context)
            }
        } else performWrite(write)
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { image ->
        writeSession.finishCoverPick(image?.toString())?.let(::requestWrite)
    }
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val sleepEndsAt by viewModel.sleepEndsAt.collectAsStateWithLifecycle()
    var showSleep by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showAudioFx by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = current.durationMs.coerceAtLeast(1L)

    if (showAudioFx) {
        AudioFxDialog(onDismiss = { showAudioFx = false })
    }

    if (showSleep) {
        AlertDialog(
            onDismissRequest = { showSleep = false },
            title = { TelosCyberHeading {  Text(stringResource(I18nR.string.hc_sleep_timer))  } },
            text = {
                Column {
                    listOf(15, 30, 45, 60, 90).forEach { minutes ->
                        TextButton(onClick = {
                            viewModel.setSleepTimer(minutes)
                            showSleep = false
                        }) { Text(stringResource(I18nR.string.hc_stop_in_minutes, minutes)) }
                    }
                    if (sleepEndsAt > 0) {
                        TextButton(onClick = {
                            viewModel.setSleepTimer(0)
                            showSleep = false
                        }) { Text(stringResource(I18nR.string.hc_turn_timer_off)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showSleep = false }) { Text(stringResource(I18nR.string.hc_close)) } },
        )
    }

    editing?.let { edit ->
        key(edit.target) {
            TagEditDialog(
                tags = edit.tags,
                onSave = { newTags ->
                    editing = null
                    requestWrite(MusicTagWrite.Tags(edit.target.toString(), newTags))
                },
                onPickCover = {
                    writeSession.beginCoverPick(edit.target.toString())
                    coverPicker.launch("image/*")
                },
                onDismiss = { editing = null },
            )
        }
    }

    val upNext by viewModel.upNext.collectAsStateWithLifecycle()
    val shareFailed = stringResource(I18nR.string.au9_share_failed)
    var sheet by remember { mutableStateOf(false) }
    var sheetTab by remember { mutableStateOf(0) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    val libTrack = remember(library, current.mediaId) { library.firstOrNull { it.id.toString() == current.mediaId } }
    val artUrl = libTrack?.albumArtUri?.toString() ?: current.artUri?.toString()
    val tint by rememberArtworkTint(artUrl, MaterialTheme.colorScheme.primaryContainer, reduceAnimations)
    val top = tint.darkened(0.30f)
    val bottom = tint.darkened(0.85f)
    val white = Color.White
    val soft = Color.White.copy(alpha = 0.70f)
    val related = remember(library, current.mediaId) {
        val t = libTrack
        if (t == null) emptyList() else {
            val artistMatch = library.filter { it.id != t.id && t.artist.isNotBlank() && it.artist == t.artist }
            val genreMatch = library.filter { it.id != t.id && t.genre.isNotBlank() && it.genre == t.genre && it !in artistMatch }
            (artistMatch + genreMatch).take(40)
        }
    }

    if (showLyricsSheet && lyrics != null) {
        SyncedLyricsSheet(
            lyrics = lyrics,
            currentPositionMs = position,
            onSeekTo = { viewModel.seekTo(it) },
            onDismiss = { showLyricsSheet = false }
        )
    }

    if (sheet) {
        ModalBottomSheet(
            onDismissRequest = { sheet = false },
            containerColor = bottom.copy(alpha = 0.96f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            contentColor = white,
        ) {
            TabRow(selectedTabIndex = sheetTab, containerColor = Color.Transparent, contentColor = white) {
                listOf(I18nR.string.au10_music_up_next, I18nR.string.au10_music_lyrics, I18nR.string.au10_music_related).forEachIndexed { i, res ->
                    Tab(selected = sheetTab == i, onClick = { sheetTab = i }, text = { Text(stringResource(res)) })
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 280.dp, max = 460.dp).padding(horizontal = 16.dp)) {
                when (sheetTab) {
                    0 -> if (upNext.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(I18nR.string.au10_music_queue_empty), color = soft) }
                    } else LazyColumn(Modifier.fillMaxSize()) {
                        items(upNext.size) { i ->
                            val q = upNext[i]
                            Column(Modifier.fillMaxWidth().clickable { viewModel.playQueueIndex(q.index) }.padding(vertical = 8.dp)) {
                                Text(q.title, style = MaterialTheme.typography.bodyLarge, color = white, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(q.artist, style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    1 -> LyricsView(lyrics, position, Modifier.fillMaxSize(), activeColor = white, inactiveColor = soft)
                    else -> if (related.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(I18nR.string.au10_music_queue_empty), color = soft) }
                    } else LazyColumn(Modifier.fillMaxSize()) {
                        items(related.size) { i ->
                            val r = related[i]
                            Row(Modifier.fillMaxWidth().clickable { viewModel.play(related, i) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Cover(r, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(r.title, style = MaterialTheme.typography.bodyLarge, color = white, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(r.artist, style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Adaptive Dynamic Mesh Gradient (Contextual Dynamic Theming from Album Art)
    val animatedTop by animateColorAsState(top, animationSpec = tween(1500), label = "topColor")
    val animatedBottom by animateColorAsState(bottom, animationSpec = tween(1500), label = "bottomColor")
    val animatedSoft by animateColorAsState(tint.copy(alpha = 0.5f), animationSpec = tween(2000), label = "softColor")
    
    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "meshGlow")
    val glowOffset1 by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = tween(8000, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ), label = "glow1"
    )
    
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(animatedTop, animatedBottom)))
            .drawBehind {
                val r = size.minDimension * 0.8f
                // Glow 1 - Top Left rotating
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(animatedSoft, Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(size.width * 0.2f * glowOffset1, size.height * 0.3f),
                        radius = r
                    ),
                    radius = r
                )
                // Glow 2 - Bottom Right rotating opposite
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(animatedSoft.copy(alpha = 0.3f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(size.width * (0.8f + (1-glowOffset1)*0.2f), size.height * 0.7f),
                        radius = r * 1.2f
                    ),
                    radius = r * 1.2f
                )
            }
            .background(Color.Black.copy(alpha = 0.35f)),
    ) {
        CompositionLocalProvider(LocalContentColor provides white) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(BaseR.drawable.keyboard_arrow_down_24px), contentDescription = stringResource(I18nR.string.hc_close))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { showAudioFx = true }) {
                        Icon(painterResource(BaseR.drawable.settings_24px), contentDescription = "Audio Effects & Boost")
                    }
                    IconButton(onClick = { showSleep = true }) {
                        Icon(painterResource(BaseR.drawable.schedule_24px), contentDescription = stringResource(I18nR.string.hc_sleep_timer))
                    }
                    IconButton(onClick = { showLyricsSheet = true }) {
                        Icon(painterResource(BaseR.drawable.music_note_24px), contentDescription = "Synced Lyrics")
                    }
                    IconButton(onClick = { shareAudio(context, scope, current.uri, current.title, shareFailed) }) {
                        Icon(painterResource(BaseR.drawable.share_24px), contentDescription = stringResource(I18nR.string.menu_share))
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    if (showLyrics) {
                        LyricsView(lyrics, position, Modifier.fillMaxWidth().height(340.dp), activeColor = white, inactiveColor = soft)
                    } else {
                        val side = minOf(maxWidth * 0.92f, 360.dp)
                        val artScale by animateFloatAsState(
                            if (isPlaying || reduceAnimations) 1f else 0.9f,
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
                            label = "artScale",
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            shadowElevation = 12.dp,
                            color = Color.Transparent,
                            modifier = Modifier.size(side).graphicsLayer { scaleX = artScale; scaleY = artScale },
                        ) {
                            ArtOrNote(artUrl, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)))
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(current.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = white, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                Text(current.artist, style = MaterialTheme.typography.bodyLarge, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                val previewLine = lyrics?.synced?.takeIf { it.isNotEmpty() }?.let { l ->
                    l.getOrNull(l.indexOfLast { it.timeMs <= position }.coerceAtLeast(0))?.text?.ifBlank { null }
                }
                if (!showLyrics && previewLine != null) {
                    Text(
                        previewLine,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = white,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { showLyrics = true }.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Surface(shape = RoundedCornerShape(28.dp), color = Color.Transparent, contentColor = white, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        val sliderValue = dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f)
                        Slider(
                            state = remember(sliderValue) { SliderState(sliderValue, 0, 0f..1f) }.apply { this.value = sliderValue },
                            onValueChange = { dragging = it },
                            onValueChangeFinished = {
                                dragging?.let { viewModel.seekTo((it * duration).toLong()) }
                                dragging = null
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = white,
                                activeTrackColor = white,
                                inactiveTrackColor = Color.White.copy(alpha = 0.30f),
                            ),
                            thumb = { sliderState: SliderState -> Box(Modifier.size(14.dp).background(white, CircleShape)) },
                            track = { sliderState: SliderState ->
                                SliderDefaults.Track(
                                    sliderState = sliderState,
                                    modifier = Modifier.requiredHeight(4.dp),
                                    colors = SliderDefaults.colors(
                                        activeTrackColor = white,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.30f),
                                    ),
                                )
                            },
                        )
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(formatDuration(((dragging ?: (position.toFloat() / duration)) * duration).toLong()), style = MaterialTheme.typography.labelSmall, color = soft)
                            Text(formatDuration(current.durationMs), style = MaterialTheme.typography.labelSmall, color = soft)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            val toggleHaptic = LocalHapticFeedback.current
                            IconButton(
                                onClick = { toggleHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); viewModel.toggleShuffle() },
                                modifier = Modifier.clip(CircleShape).background(if (shuffle) Color.White.copy(alpha = 0.22f) else Color.Transparent),
                            ) {
                                Icon(painterResource(BaseR.drawable.shuffle_24px), contentDescription = stringResource(I18nR.string.hc_shuffle), tint = if (shuffle) white else soft)
                            }
                            IconButton(onClick = { viewModel.previous() }) {
                                Icon(painterResource(BaseR.drawable.skip_previous_24px), contentDescription = stringResource(I18nR.string.hc_previous))
                            }
                            FilledIconButton(
                                onClick = { viewModel.togglePlayPause() },
                                modifier = Modifier.size(72.dp),
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = white, contentColor = bottom),
                            ) {
                                Icon(painterResource(if (isPlaying) BaseR.drawable.pause_24px else BaseR.drawable.play_arrow_24px), contentDescription = stringResource(if (isPlaying) I18nR.string.au_music_pause else I18nR.string.hc_play), modifier = Modifier.size(40.dp))
                            }
                            IconButton(onClick = { viewModel.next() }) {
                                Icon(painterResource(BaseR.drawable.skip_next_24px), contentDescription = stringResource(I18nR.string.hc_next))
                            }
                            IconButton(
                                onClick = { toggleHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); viewModel.cycleRepeat() },
                                modifier = Modifier.clip(CircleShape).background(if (repeat != Player.REPEAT_MODE_OFF) Color.White.copy(alpha = 0.22f) else Color.Transparent),
                            ) {
                                Icon(
                                    painterResource(if (repeat == Player.REPEAT_MODE_ONE) BaseR.drawable.repeat_one_24px else BaseR.drawable.repeat_24px),
                                    contentDescription = stringResource(I18nR.string.hc_repeat),
                                    tint = if (repeat != Player.REPEAT_MODE_OFF) white else soft,
                                )
                            }
                        }
                    }
                }
                // chips like YouTube Music: lyrics, sleep timer, edit tags
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    @Composable
                    fun chip(label: String, enabled: Boolean = true, onClick: () -> Unit) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = if (enabled) white else soft,
                            modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f))
                                .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                    chip(stringResource(if (showLyrics) I18nR.string.au_music_show_cover else I18nR.string.au_music_show_lyrics), enabled = lyrics != null || showLyrics) { showLyrics = !showLyrics }
                    chip(stringResource(if (sleepEndsAt > 0) I18nR.string.au_music_sleep_active else I18nR.string.au_music_sleep)) { showSleep = true }
                    chip(stringResource(I18nR.string.hc_edit)) {
                        val track = current
                        val uri = track.uri
                        if (uri != null) scope.launch {
                            val tags = viewModel.readTags(context, uri)
                            if (tags == null) viewModel.reportTagReadFailure(context)
                            else editing = EditingMusicTags(uri, tags)
                        }
                    }
                }
                // YouTube Music style tabs at the bottom: tap or drag up for up next, lyrics and related
                val openDescription = stringResource(I18nR.string.au10_music_open_sheet)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).horizontalScroll(rememberScrollState())
                        .semantics { contentDescription = openDescription }
                        .draggable(rememberDraggableState { }, Orientation.Vertical, onDragStopped = { v -> if (v < -300f) sheet = true }),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(I18nR.string.au10_music_up_next, I18nR.string.au10_music_lyrics, I18nR.string.au10_music_related).forEachIndexed { i, res ->
                        Text(
                            stringResource(res).uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = soft,
                            modifier = Modifier.clip(CircleShape).clickable { sheetTab = i; sheet = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TagEditDialog(
    tags: TagEditor.Tags,
    onSave: (TagEditor.Tags) -> Unit,
    onPickCover: () -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(tags.title) }
    var artist by remember { mutableStateOf(tags.artist) }
    var album by remember { mutableStateOf(tags.album) }
    var albumArtist by remember { mutableStateOf(tags.albumArtist) }
    var genre by remember { mutableStateOf(tags.genre) }
    var year by remember { mutableStateOf(tags.year) }
    var track by remember { mutableStateOf(tags.trackNumber) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading {  Text(stringResource(I18nR.string.hc_edit_tags))  } },
        text = {
            LazyColumn {
                item {
                    @Composable
                    fun field(label: String, value: String, onChange: (String) -> Unit) {
                        OutlinedTextField(
                            value = value,
                            onValueChange = onChange,
                            label = { Text(label) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                    Column {
                        field(stringResource(I18nR.string.au_music_field_title), title) { title = it }
                        field(stringResource(I18nR.string.au_music_field_artist), artist) { artist = it }
                        field(stringResource(I18nR.string.au_music_field_album), album) { album = it }
                        field(stringResource(I18nR.string.au_music_field_album_artist), albumArtist) { albumArtist = it }
                        field(stringResource(I18nR.string.au_music_field_genre), genre) { genre = it }
                        field(stringResource(I18nR.string.au_music_field_year), year) { year = it }
                        field(stringResource(I18nR.string.au_music_field_track), track) { track = it }
                        TextButton(onClick = onPickCover) { Text(stringResource(I18nR.string.hc_change_cover)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(TagEditor.Tags(title, artist, album, albumArtist, genre, year, track))
            }) { Text(stringResource(I18nR.string.hc_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}

@Composable
private fun LyricsView(
    lyrics: de.mm20.launcher2.comms.media.Lyrics?,
    positionMs: Long,
    modifier: Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    if (lyrics == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(stringResource(I18nR.string.hc_no_lyrics_found), color = inactiveColor)
        }
        return
    }
    if (lyrics.synced.isEmpty()) {
        LazyColumn(modifier) {
            item { Text(lyrics.plain, style = MaterialTheme.typography.bodyLarge, color = activeColor) }
        }
        return
    }
    val currentIndex = lyrics.synced.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(currentIndex, lyrics) {
        listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
    }
    LazyColumn(modifier, state = listState) {
        itemsIndexed(lyrics.synced) { index, line ->
            Text(
                text = line.text.ifBlank { "…" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = if (index == currentIndex) FontWeight.Bold else FontWeight.Normal,
                color = if (index == currentIndex) activeColor else inactiveColor,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
fun AudioFxDialog(onDismiss: () -> Unit) {
    var boostPercent by remember { mutableStateOf((Math.pow(10.0, de.mm20.launcher2.comms.media.MediaAudioFx.loudnessGainMb / 2000.0) * 100).toFloat().coerceIn(100f, 200f)) }
    var bassPercent by remember { mutableStateOf(de.mm20.launcher2.comms.media.MediaAudioFx.bassStrength / 10f) }
    var spatialPercent by remember { mutableStateOf(de.mm20.launcher2.comms.media.MediaAudioFx.spatialStrength / 10f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading {  Text("Telos Audio Effects & 200% Boost")  } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    Text("Volume Boost (${boostPercent.toInt()}%)", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = boostPercent,
                        onValueChange = {
                            boostPercent = it
                            val gainMb = de.mm20.launcher2.comms.media.volumeGainMilliBel(it / 100f)
                            de.mm20.launcher2.comms.media.MediaAudioFx.setLoudnessGain(gainMb)
                        },
                        valueRange = 100f..200f
                    )
                }
                Column {
                    Text("Bass Boost (${bassPercent.toInt()}%)", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = bassPercent,
                        onValueChange = {
                            bassPercent = it
                            val strength = (it * 10f).toInt()
                            de.mm20.launcher2.comms.media.MediaAudioFx.setBassBoostStrength(strength)
                        },
                        valueRange = 0f..100f
                    )
                }
                
                // Advanced DSP Controls (RiPlay inspired)
                var speedPercent by remember { mutableStateOf(100f) }
                var pitchPercent by remember { mutableStateOf(100f) }
                
                Column {
                    Text("Playback Speed (${speedPercent.toInt()}%)", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = speedPercent,
                        onValueChange = { speedPercent = it },
                        valueRange = 50f..200f
                    )
                }
                
                Column {
                    Text("Pitch Control (${pitchPercent.toInt()}%)", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = pitchPercent,
                        onValueChange = { pitchPercent = it },
                        valueRange = 50f..200f
                    )
                }
                Column {
                    Text("3D Spatial Audio (${spatialPercent.toInt()}%)", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = spatialPercent,
                        onValueChange = {
                            spatialPercent = it
                            val strength = (it * 10f).toInt()
                            de.mm20.launcher2.comms.media.MediaAudioFx.setVirtualizerStrength(strength)
                        },
                        valueRange = 0f..100f
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Apply") }
        }
    )
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
