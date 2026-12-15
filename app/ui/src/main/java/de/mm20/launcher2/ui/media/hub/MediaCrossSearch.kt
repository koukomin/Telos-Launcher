package de.mm20.launcher2.ui.media.hub

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import de.mm20.launcher2.comms.model.RadioStation
import de.mm20.launcher2.comms.repository.RadioRepository
import de.mm20.launcher2.ui.comms.RadioViewModel
import de.mm20.launcher2.ui.media.tv.TvViewModel
import de.mm20.launcher2.comms.media.MusicLibrary
import de.mm20.launcher2.comms.media.MusicTrack
import de.mm20.launcher2.comms.media.video.VideoItem
import de.mm20.launcher2.comms.media.video.VideoLibrary
import de.mm20.launcher2.comms.search.TelosSearch
import de.mm20.launcher2.comms.stremio.MetaPreview
import de.mm20.launcher2.comms.stremio.StremioAddons
import de.mm20.launcher2.comms.stremio.StremioClient
import de.mm20.launcher2.comms.youtube.YouTubeEntry
import de.mm20.launcher2.comms.youtube.YouTubeRepository
import de.mm20.launcher2.preferences.applock.AppLockSettings
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.ui.media.music.MusicViewModel
import de.mm20.launcher2.ui.media.video.openPlayer
import de.mm20.launcher2.ui.media.youtube.YouTubeViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject
import de.mm20.launcher2.i18n.R as I18nR

private data class OnlineResults<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    val offline: Boolean = false,
    val searched: Boolean = false,
)

@Composable
internal fun MediaCrossSearch(
    musicVm: MusicViewModel,
    youtubeVm: YouTubeViewModel,
    radioVm: RadioViewModel,
    tvVm: TvViewModel,
    onClose: () -> Unit,
    onSelectSpace: (MediaSpace) -> Unit,
    onOpenStremio: (MetaPreview) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings: CommsSettings = koinInject()
    val locks: AppLockSettings = koinInject()
    val addonStore: StremioAddons = koinInject()
    val stremio: StremioClient = koinInject()
    val youtube: YouTubeRepository = koinInject()
    val radio: RadioRepository = koinInject()
    val enabled by remember(locks) { locks.enabled }.collectAsState(initial = null)
    val tabs by remember(locks) { locks.lockedVirtualAppTabs }.collectAsState(initial = null)
    val apps by remember(locks) { locks.lockedVirtualApps }.collectAsState(initial = null)
    val notice by addonStore.noticeAccepted.collectAsState()
    val addons by addonStore.addons.collectAsState()

    fun allowed(tab: String, app: String): Boolean {
        return canUseMediaSource(enabled, tabs, apps, tab, app)
    }
    val musicAllowed = allowed("media_music", "telos_music_app")
    val videoAllowed = allowed("media_video", "telos_video_app")
    val radioAllowed = allowed("media_radio", "telos_radio_app")
    val tvAllowed = allowed("media_tv", "telos_tv_app")
    val tvAccepted by tvVm.disclaimerShown.collectAsState()
    val tvHome by tvVm.home.collectAsState()
    val favorites by remember(radio) { radio.observeFavorites().catch { emit(emptyList()) } }.collectAsState(initial = emptyList())
    val stremioAllowed = allowed("media_stremio", "telos_stremio_app") && notice
    val youtubeAllowed = allowed("media_youtube", "telos_youtube_app")
    val youtubeMusicAllowed = allowed("media_youtube_music", "telos_youtube_music_app")
    val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val videoPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    fun offline(): Boolean = runCatching {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
        capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == false || capabilities == null
    }.getOrDefault(false)
    val audioGranted = granted(audioPermission)
    val videoGranted = granted(videoPermission)

    val tracks by produceState<List<MusicTrack>>(emptyList(), musicAllowed, audioGranted) {
        value = if (musicAllowed && audioGranted) {
            val options = settings.snapshot.first()
            try { MusicLibrary.load(context, options.mediaMusicFolder, options.mediaIncludeHiddenAndNomedia) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { emptyList() }
        } else emptyList()
    }
    val videos by produceState<List<VideoItem>>(emptyList(), videoAllowed, videoGranted) {
        value = if (videoAllowed && videoGranted) {
            try { VideoLibrary.load(context) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { emptyList() }
        } else emptyList()
    }
    var query by rememberSaveable { mutableStateOf("") }
    var videoOnline by remember { mutableStateOf(OnlineResults<YouTubeEntry>()) }
    var musicOnline by remember { mutableStateOf(OnlineResults<YouTubeEntry>()) }
    var addonOnline by remember { mutableStateOf(OnlineResults<MetaPreview>()) }
    var radioOnline by remember { mutableStateOf(OnlineResults<RadioStation>()) }
    var videoJob by remember { mutableStateOf<Job?>(null) }
    var musicJob by remember { mutableStateOf<Job?>(null) }
    var addonJob by remember { mutableStateOf<Job?>(null) }
    var radioJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(youtubeAllowed, youtubeMusicAllowed, stremioAllowed, radioAllowed) {
        if (!youtubeAllowed) { videoJob?.cancel(); videoOnline = OnlineResults() }
        if (!youtubeMusicAllowed) { musicJob?.cancel(); musicOnline = OnlineResults() }
        if (!stremioAllowed) { addonJob?.cancel(); addonOnline = OnlineResults() }
        if (!radioAllowed) { radioJob?.cancel(); radioOnline = OnlineResults() }
    }

    fun resetSearch() {
        videoJob?.cancel(); musicJob?.cancel(); addonJob?.cancel(); radioJob?.cancel()
        videoOnline = OnlineResults(); musicOnline = OnlineResults(); addonOnline = OnlineResults(); radioOnline = OnlineResults()
    }
    fun searchYoutube(music: Boolean) {
        val input = query.trim()
        if (input.isEmpty()) return
        if (music) musicJob?.cancel() else videoJob?.cancel()
        val job = scope.launch {
            if (music) musicOnline = OnlineResults(loading = true) else videoOnline = OnlineResults(loading = true)
            val result = try {
                val entries = withTimeoutOrNull(20_000) { youtube.search(input, music) }
                if (entries == null) OnlineResults<YouTubeEntry>(failed = true, offline = offline(), searched = true)
                else OnlineResults(items = entries.take(8), searched = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                OnlineResults<YouTubeEntry>(failed = true, offline = offline(), searched = true)
            }
            if (music) musicOnline = result else videoOnline = result
        }
        if (music) musicJob = job else videoJob = job
    }
    fun searchRadio() {
        val input = query.trim()
        if (input.isEmpty()) return
        radioJob?.cancel()
        radioJob = scope.launch {
            radioOnline = OnlineResults(loading = true)
            radioOnline = try {
                val result = withTimeoutOrNull(20_000) { radio.searchStations(input) }
                if (result == null) OnlineResults(failed = true, offline = offline(), searched = true)
                else OnlineResults(items = result.take(8), searched = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                OnlineResults(failed = true, offline = offline(), searched = true)
            }
        }
    }
    fun searchAddons() {
        val input = query.trim()
        if (input.isEmpty()) return
        addonJob?.cancel()
        addonJob = scope.launch {
            addonOnline = OnlineResults(loading = true)
            val catalogs = addons.flatMap { addon ->
                addon.manifest.catalogs.filter { catalog ->
                    catalog.searchable && catalog.extras.none { it.isRequired && it.name != "search" }
                }.map { addon to it }
            }.take(12)
            val entries = mutableListOf<MetaPreview>()
            var failed = false
            for (batch in catalogs.chunked(4)) {
                val results = coroutineScope {
                    batch.map { (addon, catalog) ->
                        async { withTimeoutOrNull(12_000) { stremio.catalogResult(addon, catalog, mapOf("search" to input)) } }
                    }.awaitAll()
                }
                for (result in results) {
                    if (result == null || result.isFailure) failed = true
                    else entries.addAll(result.getOrThrow())
                }
            }
            addonOnline = OnlineResults(entries.distinctBy { it.type to it.id }.take(8), failed = failed, offline = failed && offline(), searched = true)
        }
    }

    AlertDialog(
        onDismissRequest = { resetSearch(); onClose() },
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { de.mm20.launcher2.ui.component.TelosCyberHeading { Text(stringResource(I18nR.string.hc_search) + " · " + stringResource(I18nR.string.fit_sources_tab)) } },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { resetSearch(); query = it },
                    label = { Text(stringResource(I18nR.string.hc_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (query.isNotBlank()) {
                    if (musicAllowed) {
                        Text(stringResource(I18nR.string.au9_mediahub_space_music), style = MaterialTheme.typography.titleSmall)
                        if (!audioGranted) {
                            Text(stringResource(I18nR.string.hc_allow_access_to_your_music_to_build_the))
                            TextButton(onClick = { onSelectSpace(MediaSpace.Music); onClose() }) {
                                Text(stringResource(I18nR.string.hc_allow))
                            }
                        } else {
                            val found = remember(tracks, query) { TelosSearch.filter(tracks, query) { listOf(it.title, it.artist, it.album) }.take(8) }
                            if (found.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_no_results))
                            found.forEach { track ->
                                TextButton(onClick = { musicVm.play(listOf(track), 0); onSelectSpace(MediaSpace.Music); onClose() }) {
                                    Text(track.title + " · " + track.artist, maxLines = 2)
                                }
                            }
                        }
                    }
                    if (videoAllowed) {
                        Text(stringResource(I18nR.string.au9_mediahub_space_video), style = MaterialTheme.typography.titleSmall)
                        if (!videoGranted) {
                            Text(stringResource(I18nR.string.hc_allow_access_to_your_videos_to_build_the))
                            TextButton(onClick = { onSelectSpace(MediaSpace.Video); onClose() }) {
                                Text(stringResource(I18nR.string.hc_allow))
                            }
                        } else {
                            val found = remember(videos, query) { TelosSearch.filter(videos, query) { listOf(it.title, it.fileName, it.folder) }.take(8) }
                            if (found.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_no_results))
                            found.forEach { video ->
                                TextButton(onClick = { openPlayer(context, listOf(video), 0); onClose() }) {
                                    Text(video.title, maxLines = 2)
                                }
                            }
                        }
                    }
                    if (radioAllowed) {
                        Text(stringResource(I18nR.string.au9_mediahub_space_radio), style = MaterialTheme.typography.titleSmall)
                        val matching = remember(favorites, query) { TelosSearch.filter(favorites, query) { listOf(it.name) }.take(8) }
                        matching.forEach { station ->
                            TextButton(onClick = { radioVm.playStation(station); onSelectSpace(MediaSpace.Radio); onClose() }) {
                                Text(station.name, maxLines = 2)
                            }
                        }
                        OnlineSection(null, radioOnline, ::searchRadio) { station ->
                            radioVm.playStation(station); onSelectSpace(MediaSpace.Radio); onClose()
                        }
                    }
                    if (tvAllowed && tvAccepted) {
                        Text(stringResource(I18nR.string.au12_tvui_space_tv), style = MaterialTheme.typography.titleSmall)
                        val channels = tvHome.channels
                        if (channels.isNotEmpty()) {
                            val matching = remember(channels, query) { TelosSearch.filter(channels, query) { listOf(it.name) + it.altNames }.take(8) }
                            if (matching.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_no_results))
                            matching.forEach { channel ->
                                TextButton(onClick = { tvVm.play(channel, matching); onSelectSpace(MediaSpace.Tv); onClose() }) {
                                    Text(channel.name, maxLines = 2)
                                }
                            }
                        }
                        TextButton(onClick = { tvVm.setQuery(query); onSelectSpace(MediaSpace.Tv); onClose() }) {
                            Text(stringResource(I18nR.string.hc_search))
                        }
                    }
                    if (youtubeAllowed) {
                        OnlineSection(stringResource(I18nR.string.telos_youtube_label), videoOnline, { searchYoutube(false) }) { entry ->
                            youtubeVm.play(context, entry, false); onSelectSpace(MediaSpace.YouTube); onClose()
                        }
                    }
                    if (youtubeMusicAllowed) {
                        OnlineSection(stringResource(I18nR.string.telos_youtube_music_label), musicOnline, { searchYoutube(true) }) { entry ->
                            youtubeVm.play(context, entry, true); onSelectSpace(MediaSpace.YouTubeMusic); onClose()
                        }
                    }
                    if (stremioAllowed) {
                        Text(stringResource(I18nR.string.au22_stremio_label), style = MaterialTheme.typography.titleSmall)
                        if (addons.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_empty))
                        else OnlineSection(null, addonOnline, ::searchAddons) { preview -> onOpenStremio(preview); onClose() }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { resetSearch(); onClose() }) { Text(stringResource(I18nR.string.hc_close)) } },
    )
}

@Composable
private fun <T> OnlineSection(title: String?, state: OnlineResults<T>, onSearch: () -> Unit, onOpen: (T) -> Unit) {
    if (title != null) Text(title, style = MaterialTheme.typography.titleSmall)
    OutlinedButton(onClick = onSearch, enabled = !state.loading) {
        Text(stringResource(if (state.failed) I18nR.string.hc_retry else I18nR.string.hc_search_online))
    }
    if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (state.failed) Text(
        stringResource(if (state.offline) I18nR.string.dl_block_offline else I18nR.string.hc_failed_try_again),
        color = MaterialTheme.colorScheme.error,
    )
    if (state.searched && !state.failed && state.items.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_no_results))
    state.items.forEach { entry ->
        val titleText = when (entry) {
            is YouTubeEntry -> entry.title
            is MetaPreview -> entry.name
            is RadioStation -> entry.name
            else -> ""
        }
        TextButton(onClick = { onOpen(entry) }) { Text(titleText, maxLines = 2) }
    }
}
