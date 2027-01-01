package de.mm20.launcher2.ui.media.music

import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.pressScale
import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.widget.Toast
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.verticalScroll
import de.mm20.launcher2.ui.component.AppPermissionSettingsButton
import de.mm20.launcher2.ui.component.openPermissionSettings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat

import de.mm20.launcher2.ui.common.share.ShareActions
import de.mm20.launcher2.ui.component.dragSelectList
import org.koin.compose.koinInject
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.comms.media.MusicTrack
import kotlinx.serialization.Serializable

@Serializable
data object MusicRoute : NavKey

/** A group of tracks shown on its own page (an album or an artist) */
data class TrackGroup(val title: String, val subtitle: String, val tracks: List<MusicTrack>)

@Composable
fun MusicScreen(
    /** Telos Media: open the full player (asked by its mini player) */
    openNowPlaying: Boolean = false,
    onOpenNowPlayingConsumed: () -> Unit = {},
    onNowPlayingOpenChange: (Boolean) -> Unit = {},
    openLibraryRequest: Long = 0L,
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
    }

    val history by viewModel.history.collectAsStateWithLifecycle()
    val performanceSettings = koinInject<de.mm20.launcher2.preferences.ui.PerformanceSettings>()
    val reduceFlow = remember(performanceSettings) { performanceSettings.reduceAnimations }
    val reduceAnimations by reduceFlow.collectAsStateWithLifecycle(false)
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
    val tabHistory = rememberVirtualTabHistory(tab) { tab = it }
    var query by rememberSaveable { mutableStateOf("") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var group by remember { mutableStateOf<TrackGroup?>(null) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var consumedLibraryRequest by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(openLibraryRequest) {
        if (openLibraryRequest != 0L && openLibraryRequest != consumedLibraryRequest) {
            consumedLibraryRequest = openLibraryRequest
            group = null
            showNowPlaying = false
            searchExpanded = false
            query = ""
            tabHistory.select(1)
        }
    }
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
            if (!de.mm20.launcher2.ui.media.LocalInMediaHub.current) {
                val spectrumOn by commsSettingsEarly.mediaMusicSpectrum.collectAsStateWithLifecycle(true)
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
            containerColor = virtualAppPopup(),
            onDismissRequest = {
                commsSettings.setMediaMusicFirstTimeAsked(true)
                showFirstTimeDialog = false
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(BaseR.drawable.headphones_24px), contentDescription = null, tint = de.mm20.launcher2.ui.component.TelosCyber.NeonCyan)
                    Spacer(Modifier.width(8.dp))
                    TelosCyberHeading { Text(stringResource(I18nR.string.mrtv_music_scan_title)) }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(I18nR.string.mrtv_music_scan_choose),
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
                                Text(stringResource(I18nR.string.mrtv_music_scan_entire), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(stringResource(I18nR.string.mrtv_music_scan_entire_summary), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                Text(stringResource(I18nR.string.mrtv_music_scan_folder), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(stringResource(I18nR.string.mrtv_music_scan_folder_summary), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            .toggleable(value = includeHidden, role = Role.Switch) {
                                commsSettings.setMediaIncludeHiddenAndNomedia(it)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Switch(checked = includeHidden, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(stringResource(I18nR.string.mrtv_music_include_hidden), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(stringResource(I18nR.string.mrtv_music_include_hidden_off), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            containerColor = virtualAppPopup(),
            onDismissRequest = { showFolderChooser = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(BaseR.drawable.folder_24px), contentDescription = null, tint = de.mm20.launcher2.ui.component.TelosCyber.NeonCyan)
                    Spacer(Modifier.width(8.dp))
                    TelosCyberHeading { Text(stringResource(I18nR.string.mrtv_music_folder_settings)) }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(I18nR.string.mrtv_music_folder_select), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { customInput = it },
                        label = { Text(stringResource(I18nR.string.mrtv_music_folder_path)) },
                        placeholder = { Text(stringResource(I18nR.string.mrtv_music_folder_example)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(stringResource(I18nR.string.mrtv_music_common_folders), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    ) {
                        FilterChip(
                            selected = customInput.isBlank(),
                            onClick = { customInput = "" },
                            label = { Text(stringResource(I18nR.string.mrtv_music_all_device)) },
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

                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .toggleable(value = includeHidden, role = Role.Switch) {
                                commsSettings.setMediaIncludeHiddenAndNomedia(it)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Switch(checked = includeHidden, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(stringResource(I18nR.string.mrtv_music_include_hidden), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(stringResource(I18nR.string.mrtv_music_default_off), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(I18nR.string.hc_allow_access_to_your_music_to_build_the), style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = { permissionLauncher.launch(permission) },
                        modifier = Modifier.padding(top = 16.dp),
                    ) { Text(stringResource(I18nR.string.hc_allow)) }
                    AppPermissionSettingsButton { context.openPermissionSettings() }
                }
            } else {
                if (group == null && !showNowPlaying) {
                    val commsSettings = koinInject<de.mm20.launcher2.preferences.comms.CommsSettings>()
                    val spectrumOn by commsSettings.mediaMusicSpectrum.collectAsStateWithLifecycle(true)
                    if (spectrumOn && playing) de.mm20.launcher2.ui.media.AudioSpectrumVisualizer(isPlaying = playing, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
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
                        filtered.isEmpty() && query.isNotBlank() -> de.mm20.launcher2.ui.component.SearchEmptyState(query, onClear = { query = "" })
                        tab == 0 && genre != null && homeTracks.isEmpty() -> Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            MusicEmptyState(stringResource(I18nR.string.mrtv_music_genre_empty))
                            TextButton(onClick = { genre = null }) {
                                Text(stringResource(I18nR.string.mrtv_music_genre_clear))
                            }
                        }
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
                            columns = GridCells.Adaptive(minSize = 160.dp),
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
