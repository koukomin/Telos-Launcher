package de.mm20.launcher2.ui.media.hub

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import de.mm20.launcher2.comms.stremio.Addon
import de.mm20.launcher2.comms.stremio.AddonCatalog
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
import de.mm20.launcher2.ui.media.youtube.YouTubeNoticePreferences
import de.mm20.launcher2.ui.media.youtube.YouTubeUseNoticeDialog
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
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

private data class OnlineResults<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    val offline: Boolean = false,
    val searched: Boolean = false,
)

private data class LocalResults<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
)

@Composable
fun MediaCrossSearch(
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
    val enabled by remember(locks) { locks.enabled }.collectAsStateWithLifecycle(initialValue = null)
    val tabs by remember(locks) { locks.lockedVirtualAppTabs }.collectAsStateWithLifecycle(initialValue = null)
    val apps by remember(locks) { locks.lockedVirtualApps }.collectAsStateWithLifecycle(initialValue = null)
    val notice by addonStore.noticeAccepted.collectAsStateWithLifecycle()
    val addons by addonStore.addons.collectAsStateWithLifecycle()

    fun allowed(tab: String, app: String): Boolean {
        return canUseMediaSource(enabled, tabs, apps, tab, app)
    }
    val musicAllowed = allowed("media_music", "telos_music_app")
    val videoAllowed = allowed("media_video", "telos_video_app")
    val radioAllowed = allowed("media_radio", "telos_radio_app")
    val tvAllowed = allowed("media_tv", "telos_tv_app")
    val tvAccepted by tvVm.disclaimerShown.collectAsStateWithLifecycle()
    val tvHome by tvVm.home.collectAsStateWithLifecycle()
    val favorites by remember(radio) { radio.observeFavorites().catch { emit(emptyList()) } }.collectAsStateWithLifecycle(initialValue = emptyList())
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

    var musicRetry by remember { mutableIntStateOf(0) }
    var videoRetry by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf(LocalResults<MusicTrack>()) }
    var videos by remember { mutableStateOf(LocalResults<VideoItem>()) }
    LaunchedEffect(musicAllowed, audioGranted, musicRetry) {
        if (!musicAllowed || !audioGranted) tracks = LocalResults()
        else {
            tracks = tracks.copy(loading = true, failed = false)
            try {
                val options = settings.snapshot.first()
                tracks = LocalResults(items = MusicLibrary.load(context, options.mediaMusicFolder, options.mediaIncludeHiddenAndNomedia, strict = true))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { tracks = tracks.copy(loading = false, failed = true) }
        }
    }
    LaunchedEffect(videoAllowed, videoGranted, videoRetry) {
        if (!videoAllowed || !videoGranted) videos = LocalResults()
        else {
            videos = videos.copy(loading = true, failed = false)
            try { videos = LocalResults(items = VideoLibrary.load(context, strict = true)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { videos = videos.copy(loading = false, failed = true) }
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val appContext = context.applicationContext
    val youtubeNotice = remember(appContext) { YouTubeNoticePreferences(appContext) }
    var pendingYouTubeNotice by remember { mutableStateOf<Boolean?>(null) }
    var videoOnline by remember { mutableStateOf(OnlineResults<YouTubeEntry>()) }
    var musicOnline by remember { mutableStateOf(OnlineResults<YouTubeEntry>()) }
    var addonOnline by remember { mutableStateOf(OnlineResults<MetaPreview>()) }
    var radioOnline by remember { mutableStateOf(OnlineResults<RadioStation>()) }
    var videoJob by remember { mutableStateOf<Job?>(null) }
    var musicJob by remember { mutableStateOf<Job?>(null) }
    var addonJob by remember { mutableStateOf<Job?>(null) }
    var radioJob by remember { mutableStateOf<Job?>(null) }
    var failedCatalogs by remember { mutableStateOf<List<Pair<Addon, AddonCatalog>>>(emptyList()) }

    LaunchedEffect(youtubeAllowed, youtubeMusicAllowed, stremioAllowed, radioAllowed) {
        if (!youtubeAllowed) { videoJob?.cancel(); videoOnline = OnlineResults() }
        if (!youtubeMusicAllowed) { musicJob?.cancel(); musicOnline = OnlineResults() }
        if (!stremioAllowed) { addonJob?.cancel(); addonOnline = OnlineResults(); failedCatalogs = emptyList() }
        if (!radioAllowed) { radioJob?.cancel(); radioOnline = OnlineResults() }
    }

    fun resetSearch() {
        videoJob?.cancel(); musicJob?.cancel(); addonJob?.cancel(); radioJob?.cancel()
        videoOnline = OnlineResults(); musicOnline = OnlineResults(); addonOnline = OnlineResults(); radioOnline = OnlineResults(); failedCatalogs = emptyList()
    }
    fun searchYoutube(music: Boolean) {
        val input = query.trim()
        if (input.isEmpty()) return
        if (music) musicJob?.cancel() else videoJob?.cancel()
        val job = scope.launch {
            if (music) musicOnline = musicOnline.copy(loading = true, failed = false) else videoOnline = videoOnline.copy(loading = true, failed = false)
            val result = try {
                val entries = withTimeoutOrNull(20_000) { youtube.search(input, music) }
                if (entries == null) (if (music) musicOnline else videoOnline).copy(loading = false, failed = true, offline = offline(), searched = true)
                else OnlineResults(items = entries, searched = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                (if (music) musicOnline else videoOnline).copy(loading = false, failed = true, offline = offline(), searched = true)
            }
            if (music) musicOnline = result else videoOnline = result
        }
        if (music) musicJob = job else videoJob = job
    }
    fun requestYouTubeSearch(music: Boolean) {
        if (query.isBlank()) return
        if (youtubeNotice.seen(music)) searchYoutube(music) else pendingYouTubeNotice = music
    }
    pendingYouTubeNotice?.let { music ->
        YouTubeUseNoticeDialog(
            onAcknowledge = {
                youtubeNotice.acknowledge(music)
                pendingYouTubeNotice = null
                if (if (music) youtubeMusicAllowed else youtubeAllowed) searchYoutube(music)
            },
            onDismiss = { pendingYouTubeNotice = null },
        )
    }
    fun searchRadio() {
        val input = query.trim()
        if (input.isEmpty()) return
        radioJob?.cancel()
        radioJob = scope.launch {
            radioOnline = radioOnline.copy(loading = true, failed = false)
            radioOnline = try {
                val result = withTimeoutOrNull(20_000) { radio.searchStations(input) }
                if (result == null) radioOnline.copy(loading = false, failed = true, offline = offline(), searched = true)
                else OnlineResults(items = result, searched = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                radioOnline.copy(loading = false, failed = true, offline = offline(), searched = true)
            }
        }
    }
    var catalogProgress by remember { mutableStateOf<List<Triple<String, Int, Int>>>(emptyList()) }
    fun searchAddons(retry: Addon? = null) {
        val input = query.trim()
        if (input.isEmpty()) return
        addonJob?.cancel()
        addonJob = scope.launch {
            addonOnline = addonOnline.copy(loading = true, failed = false)
            val catalogs = if (retry != null) failedCatalogs.filter { it.first == retry } else addons.flatMap { addon ->
                addon.manifest.catalogs.filter { catalog ->
                    catalog.searchable && catalog.extras.none { it.isRequired && it.name != "search" }
                }.map { addon to it }
            }
            val totals = catalogs.groupingBy { it.first }.eachCount()
            val completed = mutableMapOf<Addon, Int>()
            fun progress() = totals.map { (addon, count) ->
                Triple(addon.manifest.name, completed[addon] ?: 0, count)
            }
            catalogProgress = progress()
            val previous = addonOnline.items
            val entries = if (retry == null) mutableListOf<MetaPreview>() else previous.toMutableList()
            val failures = if (retry == null) mutableListOf() else failedCatalogs.filter { it.first != retry }.toMutableList()
            for (batch in catalogs.chunked(4)) {
                val results = coroutineScope {
                    batch.map { (addon, catalog) ->
                        async { withTimeoutOrNull(12_000) { stremio.catalogResult(addon, catalog, mapOf("search" to input)) } }
                    }.awaitAll()
                }
                results.forEachIndexed { index, result ->
                    if (result == null || result.isFailure) failures.add(batch[index])
                    else entries.addAll(result.getOrThrow())
                }
                batch.forEach { (addon, _) -> completed[addon] = (completed[addon] ?: 0) + 1 }
                catalogProgress = progress()
                addonOnline = addonOnline.copy(items = entries.distinctBy { it.type to it.id })
            }
            failedCatalogs = failures
            val failed = failures.isNotEmpty()
            addonOnline = OnlineResults((entries + if (failed) previous else emptyList()).distinctBy { it.type to it.id }, failed = failed, offline = failed && offline(), searched = true)
        }
    }

    TelosDialog(
        scrollableBody = false,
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
                            if (tracks.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (tracks.failed) { Text(stringResource(I18nR.string.hc_failed_try_again), color = MaterialTheme.colorScheme.error); TextButton(onClick = { musicRetry++ }) { Text(stringResource(I18nR.string.hc_retry)) } }
                            val found = remember(tracks.items, query) { TelosSearch.filter(tracks.items, query) { listOf(it.title, it.artist, it.album) } }
                            var limit by remember(query) { mutableIntStateOf(8) }
                            if (found.isEmpty() && !tracks.loading && !tracks.failed) Text(stringResource(I18nR.string.au22_stremio_no_results))
                            found.take(limit).forEach { track ->
                                TextButton(onClick = { musicVm.play(listOf(track), 0); onSelectSpace(MediaSpace.Music); onClose() }) {
                                    Text(track.title + " · " + track.artist, maxLines = 2)
                                }
                            }
                            if (found.size > limit) TextButton(onClick = { limit += 40 }) { Text(stringResource(I18nR.string.hc_more)) }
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
                            if (videos.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (videos.failed) { Text(stringResource(I18nR.string.hc_failed_try_again), color = MaterialTheme.colorScheme.error); TextButton(onClick = { videoRetry++ }) { Text(stringResource(I18nR.string.hc_retry)) } }
                            val found = remember(videos.items, query) { TelosSearch.filter(videos.items, query) { listOf(it.title, it.fileName, it.folder) } }
                            var limit by remember(query) { mutableIntStateOf(8) }
                            if (found.isEmpty() && !videos.loading && !videos.failed) Text(stringResource(I18nR.string.au22_stremio_no_results))
                            found.take(limit).forEach { video ->
                                TextButton(onClick = { openPlayer(context, listOf(video), 0); onClose() }) {
                                    Text(video.title, maxLines = 2)
                                }
                            }
                            if (found.size > limit) TextButton(onClick = { limit += 40 }) { Text(stringResource(I18nR.string.hc_more)) }
                        }
                    }
                    if (radioAllowed) {
                        Text(stringResource(I18nR.string.au9_mediahub_space_radio), style = MaterialTheme.typography.titleSmall)
                        val matching = remember(favorites, query) { TelosSearch.filter(favorites, query) { listOf(it.name) } }
                        var limit by remember(query) { mutableIntStateOf(8) }
                        if (matching.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_no_results))
                        matching.take(limit).forEach { station ->
                            TextButton(onClick = { radioVm.playStation(station); onSelectSpace(MediaSpace.Radio); onClose() }) {
                                Text(station.name, maxLines = 2)
                            }
                        }
                        if (matching.size > limit) TextButton(onClick = { limit += 40 }) { Text(stringResource(I18nR.string.hc_more)) }
                        OnlineSection(null, radioOnline, ::searchRadio) { station ->
                            radioVm.playStation(station); onSelectSpace(MediaSpace.Radio); onClose()
                        }
                    }
                    if (tvAllowed && tvAccepted) {
                        Text(stringResource(I18nR.string.au12_tvui_space_tv), style = MaterialTheme.typography.titleSmall)
                        val channels = tvHome.channels
                        if (channels.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_no_results))
                        if (channels.isNotEmpty()) {
                            val matching = remember(channels, query) { TelosSearch.filter(channels, query) { listOf(it.name) + it.altNames } }
                            var limit by remember(query) { mutableIntStateOf(8) }
                            if (matching.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_no_results))
                            matching.take(limit).forEach { channel ->
                                TextButton(onClick = { tvVm.play(channel, matching); onSelectSpace(MediaSpace.Tv); onClose() }) {
                                    Text(channel.name, maxLines = 2)
                                }
                            }
                            if (matching.size > limit) TextButton(onClick = { limit += 40 }) { Text(stringResource(I18nR.string.hc_more)) }
                        }
                        TextButton(onClick = { tvVm.setQuery(query); onSelectSpace(MediaSpace.Tv); onClose() }) {
                            Text(stringResource(I18nR.string.hc_search))
                        }
                    }
                    if (youtubeAllowed) {
                        OnlineSection(stringResource(I18nR.string.telos_youtube_label), videoOnline, { requestYouTubeSearch(false) }) { entry ->
                            youtubeVm.play(context, entry, false); onSelectSpace(MediaSpace.YouTube); onClose()
                        }
                    }
                    if (youtubeMusicAllowed) {
                        OnlineSection(stringResource(I18nR.string.telos_youtube_music_label), musicOnline, { requestYouTubeSearch(true) }) { entry ->
                            youtubeVm.play(context, entry, true); onSelectSpace(MediaSpace.YouTubeMusic); onClose()
                        }
                    }
                    if (stremioAllowed) {
                        Text(stringResource(I18nR.string.au22_stremio_label), style = MaterialTheme.typography.titleSmall)
                        if (addons.isEmpty()) Text(stringResource(I18nR.string.au22_stremio_empty))
                        else {
                            if (addonOnline.loading) catalogProgress.forEach { (name, done, total) ->
                                Text(name + " · " + stringResource(I18nR.string.pdft_progress, done, total))
                            }
                            OnlineSection(null, addonOnline, { searchAddons() }) { preview -> onOpenStremio(preview); onClose() }
                            if (!addonOnline.loading) failedCatalogs.map { it.first }.distinct().forEach { addon ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(addon.name, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                                    TextButton(onClick = { searchAddons(addon) }) { Text(stringResource(I18nR.string.hc_retry)) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { resetSearch(); onClose() }) { Text(stringResource(I18nR.string.hc_close)) } },
    )
}

@Composable
private fun <T> OnlineSection(title: String?, state: OnlineResults<T>, onSearch: () -> Unit, onOpen: (T) -> Unit) {
    var limit by remember(state.items) { mutableIntStateOf(8) }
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
    state.items.take(limit).forEach { entry ->
        val titleText = when (entry) {
            is YouTubeEntry -> entry.title
            is MetaPreview -> entry.name
            is RadioStation -> entry.name
            else -> ""
        }
        TextButton(onClick = { onOpen(entry) }) { Text(titleText, maxLines = 2) }
    }
    if (state.items.size > limit) TextButton(onClick = { limit += 40 }) { Text(stringResource(I18nR.string.hc_more)) }
}
