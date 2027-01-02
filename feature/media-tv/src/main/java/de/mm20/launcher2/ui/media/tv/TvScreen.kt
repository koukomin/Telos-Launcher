package de.mm20.launcher2.ui.media.tv

import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.comms.tv.TvChannel
import de.mm20.launcher2.comms.tv.TvIndex
import de.mm20.launcher2.comms.tv.TvSaveResult
import de.mm20.launcher2.preferences.ui.PerformanceSettings
import de.mm20.launcher2.ui.common.share.ShareActions
import de.mm20.launcher2.ui.media.MediaFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.util.Locale
import java.util.Date

private class EditTarget(val channel: TvChannel?)

/** Telos TV: live channels of the iptv-org catalog and the user's own channels. Lives inside Telos Media. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvScreen() {
    val vm: TvViewModel = viewModel()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val performanceSettings = koinInject<PerformanceSettings>()
    val reduceAnimations by performanceSettings.reduceAnimations.collectAsStateWithLifecycle(false)

    val disclaimer by vm.disclaimerShown.collectAsStateWithLifecycle()
    val load by vm.load.collectAsStateWithLifecycle()
    val disclaimerGreece by vm.disclaimerGreece.collectAsStateWithLifecycle()
    val playerOpen by vm.playerOpen.collectAsStateWithLifecycle()
    val current by vm.controller.currentChannel.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()

    // nothing is downloaded before the disclaimer was accepted
    LaunchedEffect(disclaimer) { if (disclaimer) vm.load() }
    LaunchedEffect(current, playerOpen) { if (current == null && playerOpen) vm.minimizePlayer() }

    var edit by remember { mutableStateOf<EditTarget?>(null) }
    var deleteTarget by remember { mutableStateOf<TvChannel?>(null) }
    var showCountries by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showPlayback by rememberSaveable { mutableStateOf(false) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val importM3uLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val r = vm.importM3u(uri)
            when {
                r == null -> toast(context.getString(I18nR.string.au12_tvui_import_failed))
                r.tooLarge -> toast(context.getString(I18nR.string.au11_tvdata_import_too_large))
                else -> {
                    val base = context.getString(I18nR.string.au11_tvdata_import_result, r.added, r.skipped)
                    toast(if (r.truncated) base + "\n" + context.getString(I18nR.string.au11_tvdata_import_truncated) else base)
                }
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            toast(context.getString(if (vm.exportBackup(uri)) I18nR.string.au_radio_backup_saved else I18nR.string.au_radio_backup_save_failed))
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val n = vm.restoreBackup(uri)
            toast(if (n >= 0) context.getString(I18nR.string.au12_tvui_restored, n) else context.getString(I18nR.string.au_radio_restore_failed))
        }
    }

    MediaFrame(
        title = stringResource(I18nR.string.au12_tvui_title),
        actions = {
            if (disclaimer && load == TvLoad.Ready) {
                IconButton(onClick = { edit = EditTarget(null) }) {
                    Icon(painterResource(BaseR.drawable.add_24px), contentDescription = stringResource(I18nR.string.au12_tvui_add_channel))
                }
            }
            if (disclaimer || de.mm20.launcher2.ui.media.LocalInMediaHub.current) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.hc_more))
                    }
                    TelosDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        de.mm20.launcher2.ui.media.hub.MediaHubSettingsItems { menuOpen = false }
                        if (disclaimer) {
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.hc_refresh)) },
                                onClick = { menuOpen = false; vm.refresh() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.au15_tvbg_menu_playback)) },
                                onClick = { menuOpen = false; showPlayback = true },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.au12_tvui_import_m3u)) },
                                onClick = {
                                    menuOpen = false
                                    importM3uLauncher.launch(
                                        arrayOf("text/*", "audio/x-mpegurl", "application/vnd.apple.mpegurl", "application/octet-stream")
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.au12_tvui_export_tv)) },
                                onClick = { menuOpen = false; exportLauncher.launch("telos-tv-backup.json") },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.au12_tvui_import_tv)) },
                                onClick = { menuOpen = false; restoreLauncher.launch(arrayOf("*/*")) },
                            )
                        }
                    }
                }
            }
        },
    ) {
        when {
            !disclaimer -> DisclaimerCard(onAccept = { vm.accept() }, greece = disclaimerGreece)
            load == TvLoad.Ready -> TvHomeContent(
                vm = vm,
                reduceAnimations = reduceAnimations,
                onEdit = { edit = EditTarget(it) },
                onDelete = { deleteTarget = it },
                onShowCountries = { showCountries = true },
            )
            load == TvLoad.Failed -> Column(
                Modifier.fillMaxSize().padding(32.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(stringResource(I18nR.string.au12_tvui_load_failed), textAlign = TextAlign.Center)
                Button(onClick = { vm.retryLoad() }, modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(I18nR.string.hc_retry))
                }
            }
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                TvSkeleton(reduceAnimations)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(I18nR.string.au12_tvui_loading), modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
    }

    if (showCountries) {
        TvCountrySheet(vm, onDismiss = { showCountries = false })
    }
    if (showPlayback) {
        TvPlaybackSheet(vm, onDismiss = { showPlayback = false })
    }
    edit?.let { target ->
        TvChannelDialog(vm, target.channel, onDismiss = { edit = null })
    }
    deleteTarget?.let { ch ->
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { deleteTarget = null },
            title = { TelosCyberHeading {  Text(ch.name, maxLines = 2, overflow = TextOverflow.Ellipsis)  } },
            text = { Text(stringResource(I18nR.string.mrtv_tv_delete_body)) },
            confirmButton = {
                TextButton(onClick = { vm.deleteCustom(ch.id); deleteTarget = null }) {
                    Text(stringResource(I18nR.string.hc_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(I18nR.string.hc_cancel)) }
            },
        )
    }
    if (playerOpen && current != null) {
        TvPlayerDialog(vm, favoriteIds, reduceAnimations, onMinimize = { vm.minimizePlayer() })
    }
}

@Composable
private fun DisclaimerCard(onAccept: () -> Unit, greece: Boolean) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(I18nR.string.au12_tvui_disclaimer_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(stringResource(I18nR.string.au12_tvui_disclaimer_text), style = MaterialTheme.typography.bodyMedium)
                if (greece) {
                    Text(stringResource(I18nR.string.au13_tvextraui_disclaimer_extra), style = MaterialTheme.typography.bodyMedium)
                }
                Button(onClick = onAccept, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(I18nR.string.au12_tvui_accept))
                }
            }
        }
    }
}

/**
 * A key that changes when the programme guide changed, when it was switched, when Greece was (de)selected and
 * every minute while the screen is at least started. [refresh] also asks for a (silent, rate limited) guide
 * refresh each time the screen starts or resumes.
 */
@Composable
fun rememberTvEpgKey(vm: TvViewModel, refresh: Boolean): Any {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val version by vm.epgVersion.collectAsStateWithLifecycle()
    val enabled by vm.epgEnabled.collectAsStateWithLifecycle()
    val greece by vm.greeceSelected.collectAsStateWithLifecycle()
    var minute by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (refresh) vm.refreshEpg()
            minute++
            while (true) {
                delay(60_000)
                minute++
            }
        }
    }
    return remember(version, enabled, greece, minute) { Any() }
}

@Composable
private fun TvHomeContent(
    vm: TvViewModel,
    reduceAnimations: Boolean,
    onEdit: (TvChannel) -> Unit,
    onDelete: (TvChannel) -> Unit,
    onShowCountries: () -> Unit,
) {
    val key = rememberTvEpgKey(vm, refresh = true)
    val playerOpen by vm.playerOpen.collectAsStateWithLifecycle()
    val bad = remember(key, playerOpen) { vm.badStreamUrls() }
    val info = remember(key, bad) { TvCardInfo(key, { vm.nowNext(it) }, bad) }
    val context = LocalContext.current
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    // last used view; null = never chosen (Favorites when there is at least one favorite, otherwise Browse)
    var stored by remember { mutableStateOf(readTvView(context)) }
    val initialTab = when (stored) {
        VIEW_FAVORITES -> 0
        VIEW_GUIDE -> 2
        VIEW_BROWSE -> 1
        else -> if (favorites.isNotEmpty()) 0 else 1
    }
    var tab by remember { mutableIntStateOf(initialTab) }
    val tabHistory = rememberVirtualTabHistory(tab) {
        tab = it
        val view = when (it) { 0 -> VIEW_FAVORITES; 2 -> VIEW_GUIDE; else -> VIEW_BROWSE }
        stored = view
        saveTvView(context, view)
    }
    CompositionLocalProvider(LocalTvCardInfo provides info) {
        Column(Modifier.fillMaxSize()) {
            TvSegmentedControl(
                selected = tab,
                labels = listOf(
                    stringResource(I18nR.string.au14_tvhome_view_favorites),
                    stringResource(I18nR.string.au14_tvhome_view_browse),
                    stringResource(I18nR.string.tvcinema_view_guide),
                ),
                icons = listOf(
                    BaseR.drawable.star_24px_filled,
                    BaseR.drawable.travel_explore_24px,
                    BaseR.drawable.schedule_24px,
                ),
                reduceAnimations = reduceAnimations,
                onSelect = {
                    tabHistory.select(it)
                },
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { contentDescription = context.getString(I18nR.string.au14_tvhome_views_description) },
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> TvFavoritesBody(vm, reduceAnimations, onEdit, onDelete) { tabHistory.select(1) }
                    2 -> TvGuideBody(vm, reduceAnimations, onShowCountries)
                    else -> TvHomeBody(vm, reduceAnimations, onEdit, onDelete, onShowCountries)
                }
            }
        }
    }
}

private const val VIEW_FAVORITES = "favorites"
private const val VIEW_BROWSE = "browse"
private const val VIEW_GUIDE = "guide"

private fun readTvView(context: android.content.Context): String? = try {
    context.getSharedPreferences("telos_tv_ui", android.content.Context.MODE_PRIVATE)
        .getString("view", null)?.takeIf { it == VIEW_FAVORITES || it == VIEW_BROWSE || it == VIEW_GUIDE }
} catch (e: Exception) { null }

private fun saveTvView(context: android.content.Context, view: String) {
    try {
        context.getSharedPreferences("telos_tv_ui", android.content.Context.MODE_PRIVATE).edit().putString("view", view).apply()
    } catch (_: Exception) {
    }
}

/** Cinema grid: 3 columns on phones, more on wide windows, fewer at large font scales */
@Composable
private fun tvColumns(maxWidth: androidx.compose.ui.unit.Dp): Int {
    val fontScale = LocalDensity.current.fontScale
    return when {
        maxWidth >= 840.dp -> 6
        maxWidth >= 600.dp -> 4
        fontScale >= 1.3f -> 2
        else -> 3
    }
}

/** Favorites first: hero "Continue watching", favorites grid, then Recently watched and Your channels */
@Composable
private fun TvFavoritesBody(
    vm: TvViewModel,
    reduceAnimations: Boolean,
    onEdit: (TvChannel) -> Unit,
    onDelete: (TvChannel) -> Unit,
    onBrowse: () -> Unit,
) {
    val context = LocalContext.current
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    val custom by vm.customChannels.collectAsStateWithLifecycle()
    val playingChannel by vm.controller.currentChannel.collectAsStateWithLifecycle()
    val isPlaying by vm.controller.isPlaying.collectAsStateWithLifecycle()
    val playingId = if (isPlaying) playingChannel?.id else null
    val info = LocalTvCardInfo.current

    fun actionsFor(ch: TvChannel, moveBefore: (() -> Unit)? = null, moveAfter: (() -> Unit)? = null) = TvCardActions(
        onFavorite = { vm.setFavorite(ch.id, it) },
        onShare = { ShareActions.shareText(context, shareText(ch)) },
        onEdit = if (ch.isCustom) ({ onEdit(ch) }) else null,
        onDelete = if (ch.isCustom) ({ onDelete(ch) }) else null,
        onMoveBefore = moveBefore,
        onMoveAfter = moveAfter,
    )

    val hero = recents.firstOrNull() ?: favorites.firstOrNull()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(tvColumns(maxWidth)),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (hero != null) {
            item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                TvHeroCard(
                    channel = hero,
                    nowTitle = remember(info.key, hero.id) { vm.nowNext(hero.id)?.current?.title },
                    reduceAnimations = reduceAnimations,
                    onPlay = { vm.play(hero, if (recents.isNotEmpty()) recents else favorites) },
                )
            }
        }
        if (favorites.isEmpty()) {
            item(key = "empty:fav", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    TvEmptyState(
                        BaseR.drawable.star_24px_outlined,
                        stringResource(I18nR.string.au14_tvhome_empty_favorites_title),
                        stringResource(I18nR.string.au14_tvhome_empty_favorites_text),
                    )
                    Button(onClick = onBrowse) { Text(stringResource(I18nR.string.au14_tvhome_view_browse)) }
                }
            }
        } else {
            header("h:fav", { stringResource(I18nR.string.au14_tvhome_view_favorites) })
            items(favorites.size, key = { "f:" + favorites[it].id }) { index ->
                val ch = favorites[index]
                TvChannelCard(
                    ch, playing = ch.id == playingId, favorite = true,
                    reduceAnimations = reduceAnimations,
                    actions = actionsFor(
                        ch,
                        moveBefore = if (index > 0) ({ vm.moveFavorite(ch.id, index - 1) }) else null,
                        moveAfter = if (index < favorites.lastIndex) ({ vm.moveFavorite(ch.id, index + 1) }) else null,
                    ),
                    onClick = { vm.play(ch, favorites) },
                )
            }
        }
        val recentsNotFavorite = recents.distinctBy { it.id }.filter { it.id !in favoriteIds }
        if (recentsNotFavorite.isNotEmpty()) {
            header("h:rec", { stringResource(I18nR.string.au12_tvui_shelf_recents) })
            items(recentsNotFavorite, key = { "rec:" + it.id }) { ch ->
                TvChannelCard(
                    ch, playing = ch.id == playingId, favorite = ch.id in favoriteIds,
                    reduceAnimations = reduceAnimations, actions = actionsFor(ch),
                    onClick = { vm.play(ch, recents) },
                )
            }
        }
        if (custom.isNotEmpty()) {
            header("h:cus", { stringResource(I18nR.string.au12_tvui_shelf_custom) })
            items(custom.distinctBy { it.id }, key = { "cus:" + it.id }) { ch ->
                TvChannelCard(
                    ch, playing = ch.id == playingId, favorite = ch.id in favoriteIds,
                    reduceAnimations = reduceAnimations, actions = actionsFor(ch),
                    onClick = { vm.play(ch, custom) },
                )
            }
        }
    }
    }
}

@Composable
private fun TvHomeBody(
    vm: TvViewModel,
    reduceAnimations: Boolean,
    onEdit: (TvChannel) -> Unit,
    onDelete: (TvChannel) -> Unit,
    onShowCountries: () -> Unit,
) {
    val context = LocalContext.current
    val home by vm.home.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    val custom by vm.customChannels.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val countries by vm.selectedCountries.collectAsStateWithLifecycle()
    val status by vm.refreshStatus.collectAsStateWithLifecycle()
    val playingChannel by vm.controller.currentChannel.collectAsStateWithLifecycle()
    val isPlaying by vm.controller.isPlaying.collectAsStateWithLifecycle()
    val playingId = if (isPlaying) playingChannel?.id else null

    val localizedCategories = categories.map { it to tvCategoryName(it.id, it.name) }
        .sortedBy { it.second.lowercase(Locale.getDefault()) }

    fun actionsFor(
        ch: TvChannel,
        moveBefore: (() -> Unit)? = null,
        moveAfter: (() -> Unit)? = null,
    ) = TvCardActions(
        onFavorite = { vm.setFavorite(ch.id, it) },
        onShare = { ShareActions.shareText(context, shareText(ch)) },
        onEdit = if (ch.isCustom) ({ onEdit(ch) }) else null,
        onDelete = if (ch.isCustom) ({ onDelete(ch) }) else null,
        onMoveBefore = moveBefore,
        onMoveAfter = moveAfter,
    )

    Column(Modifier.fillMaxSize()) {
        // Sticky cinema header: search, filters and status stay put; the grid scrolls below it,
        // never underneath it (the old overlay repeated/ghosted over the channels while scrolling).
        TvBrowseHeader(vm, query, category, countries, localizedCategories, status, onShowCountries)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(tvColumns(maxWidth)),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val results = home.results
            if (results != null) {
                header("h:results", { stringResource(I18nR.string.au12_tvui_shelf_results) })
                if (results.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        TvEmptyState(BaseR.drawable.search_24px, stringResource(I18nR.string.au12_tvui_no_results), null)
                    }
                }
                items(results.distinctBy { it.id }, key = { "r:" + it.id }) { ch ->
                    TvChannelCard(
                        ch, playing = ch.id == playingId, favorite = ch.id in favoriteIds,
                        reduceAnimations = reduceAnimations, actions = actionsFor(ch),
                        onClick = { vm.play(ch, results) },
                    )
                }
            } else {
                if (category == null) {
                    val hero = recents.firstOrNull()
                    if (hero != null) {
                        item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                            TvHeroCard(
                                channel = hero,
                                nowTitle = vm.nowNext(hero.id)?.current?.title,
                                reduceAnimations = reduceAnimations,
                                onPlay = { vm.play(hero, recents) },
                            )
                        }
                    }
                    if (favorites.isEmpty()) {
                        item(key = "hint:star", span = { GridItemSpan(maxLineSpan) }) { TvStarHint(Modifier.padding(vertical = 4.dp)) }
                    }
                }
                val title: @Composable () -> String = {
                    when {
                        category != null -> categories.firstOrNull { it.id == category }
                            ?.let { tvCategoryName(it.id, it.name) }
                            ?: stringResource(I18nR.string.au12_tvui_shelf_filtered)
                        countries.size == 1 -> stringResource(
                            I18nR.string.au12_tvui_shelf_country, TvIndex.countryName(countries.first(), Locale.getDefault())
                        )
                        countries.isNotEmpty() -> stringResource(I18nR.string.au12_tvui_shelf_filtered)
                        else -> stringResource(I18nR.string.au12_tvui_shelf_suggested)
                    }
                }
                header("h:main", title)
                if (home.channels.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        TvEmptyState(BaseR.drawable.search_24px, stringResource(I18nR.string.au12_tvui_no_results), null)
                    }
                }
                items(home.channels, key = { "m:" + it.id }) { ch ->
                    TvChannelCard(
                        ch, playing = ch.id == playingId, favorite = ch.id in favoriteIds,
                        reduceAnimations = reduceAnimations, actions = actionsFor(ch),
                        onClick = { vm.play(ch, home.channels) },
                    )
                }
            }
        }
        }

    }
}

@Composable
private fun TvBrowseHeader(
    vm: TvViewModel,
    query: String,
    category: String?,
    countries: List<String>,
    localizedCategories: List<Pair<de.mm20.launcher2.comms.tv.TvCategory, String>>,
    status: de.mm20.launcher2.comms.tv.TvRefreshStatus,
    onShowCountries: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(top = 4.dp, bottom = 4.dp),
    ) {
        de.mm20.launcher2.ui.component.TelosSearchBar(
            value = query,
            onValueChange = { vm.setQuery(it) },
            placeholder = stringResource(I18nR.string.au12_tvui_search_hint),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            variant = de.mm20.launcher2.ui.component.TelosSearchVariant.Compact,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "countries") {
                val flags = countries.take(3).joinToString("") { TvIndex.flagEmoji(it) }
                AssistChip(
                    onClick = onShowCountries,
                    label = {
                        Text(
                            (if (flags.isNotEmpty()) "$flags " else "") + stringResource(I18nR.string.au12_tvui_countries),
                            maxLines = 1,
                        )
                    },
                )
            }
            item(key = "cat:all") {
                FilterChip(
                    selected = category == null,
                    onClick = { vm.setCategory(null) },
                    label = { Text(stringResource(I18nR.string.au12_tvui_chip_all)) },
                )
            }
            items(localizedCategories, key = { "cat:" + it.first.id }) { (c, label) ->
                FilterChip(
                    selected = category == c.id,
                    onClick = { vm.setCategory(if (category == c.id) null else c.id) },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
        val statusText = when {
            status.refreshing -> stringResource(I18nR.string.au12_tvui_updating)
            status.failed -> stringResource(I18nR.string.au11_tvdata_refresh_failed)
            status.lastCheckedAt == 0L -> stringResource(I18nR.string.au11_tvdata_refresh_never)
            else -> stringResource(
                I18nR.string.au12_tvui_last_checked,
                DateUtils.getRelativeTimeSpanString(status.lastCheckedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
            )
        }
        Text(
            statusText,
            style = MaterialTheme.typography.labelSmall,
            color = if (status.failed && !status.refreshing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/**
 * Programme guide from the real EPG source only: channels without guide data are not shown,
 * and nothing is invented when the guide is empty or switched off.
 */
@Composable
private fun TvGuideBody(vm: TvViewModel, reduceAnimations: Boolean, onShowCountries: () -> Unit) {
    val context = LocalContext.current
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    val home by vm.home.collectAsStateWithLifecycle()
    val info = LocalTvCardInfo.current
    val channels = remember(favorites, recents, home, info.key) {
        (favorites + recents + home.channels).distinctBy { it.id }
            .map { it to vm.programmes(it.id, limit = 4) }
            .filter { it.second.isNotEmpty() }
    }
    if (channels.isEmpty()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TvEmptyState(
                BaseR.drawable.schedule_24px,
                stringResource(I18nR.string.tvcinema_guide_empty_title),
                stringResource(I18nR.string.tvcinema_guide_empty_text),
            )
            Button(onClick = onShowCountries) { Text(stringResource(I18nR.string.tvcinema_guide_open_countries)) }
        }
        return
    }
    val timeFormat = remember { android.text.format.DateFormat.getTimeFormat(context) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(channels, key = { "g:" + it.first.id }) { (channel, programmes) ->
            Column(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large)
                    .clickable { vm.play(channel, channels.map { it.first }) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TvLogo(channel, Modifier.width(72.dp).aspectRatio(16f / 9f), corner = 10.dp)
                    Text(
                        channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                    )
                }
                programmes.forEachIndexed { index, programme ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (index == 0) stringResource(I18nR.string.tvcinema_now) else stringResource(I18nR.string.tvcinema_next),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(64.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                programme.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                timeFormat.format(Date(programme.start)) + " – " + timeFormat.format(Date(programme.stop)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (index == 0 && programme.stop > programme.start) {
                                val done = ((System.currentTimeMillis() - programme.start).toFloat() /
                                    (programme.stop - programme.start)).coerceIn(0f, 1f)
                                Box(
                                    Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp)
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)),
                                ) {
                                    Box(Modifier.fillMaxWidth(done).height(3.dp).background(MaterialTheme.colorScheme.primary))
                                }
                            }
                        }
                        if (index > 0) {
                            IconButton(onClick = {
                                val intent = android.content.Intent(android.content.Intent.ACTION_INSERT)
                                    .setData(android.provider.CalendarContract.Events.CONTENT_URI)
                                    .putExtra(android.provider.CalendarContract.Events.TITLE, channel.name + ": " + programme.title)
                                    .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, programme.start)
                                    .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, programme.stop)
                                runCatching { context.startActivity(intent) }
                            }) {
                                Icon(
                                    painterResource(BaseR.drawable.schedule_24px),
                                    contentDescription = stringResource(I18nR.string.tvcinema_remind),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.header(key: String, title: @Composable () -> String) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) {
        Text(
            title(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Name, and the first stream address for custom channels and public https streams */
private fun shareText(ch: TvChannel): String {
    val url = ch.streams.firstOrNull()?.url.orEmpty()
    return if (url.isNotEmpty() && (ch.isCustom || url.startsWith("https://"))) ch.name + "\n" + url else ch.name
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvCountrySheet(vm: TvViewModel, onDismiss: () -> Unit) {
    val countries by vm.countries.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    val selected by vm.selectedCountries.collectAsStateWithLifecycle()
    val selectedLangs by vm.selectedLanguages.collectAsStateWithLifecycle()
    val greece by vm.greeceSelected.collectAsStateWithLifecycle()
    val extraPlaylists by vm.extraPlaylistsEnabled.collectAsStateWithLifecycle()
    val epgOn by vm.epgEnabled.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val shown = remember(countries, search) {
        val q = search.trim()
        (if (q.isEmpty()) countries else countries.filter { it.name.contains(q, ignoreCase = true) || it.code.equals(q, ignoreCase = true) })
            .distinctBy { it.code } // lazy keys must be unique
    }
    val langChips = remember(languages, selectedLangs) {
        (languages.sortedByDescending { it.channelCount }.take(40) + languages.filter { it.code in selectedLangs }).distinctBy { it.code }
    }

    if (confirmClear) {
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(I18nR.string.mrtv_tv_clear_title)) },
            text = { Text(stringResource(I18nR.string.mrtv_tv_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.setCountries(emptyList()); vm.setLanguages(emptyList()); confirmClear = false
                }) { Text(stringResource(I18nR.string.au12_tvui_clear), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(I18nR.string.hc_cancel)) }
            },
        )
    }
    TelosBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxHeight(0.92f).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(I18nR.string.au12_tvui_countries), style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (selected.isEmpty()) stringResource(I18nR.string.au12_tvui_countries_none)
                        else stringResource(I18nR.string.au12_tvui_countries_selected, selected.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selected.isNotEmpty() || selectedLangs.isNotEmpty()) {
                    TextButton(onClick = { confirmClear = true }) {
                        Text(stringResource(I18nR.string.au12_tvui_clear))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_done)) }
            }
            if (langChips.isNotEmpty()) {
                Text(
                    stringResource(I18nR.string.au12_tvui_languages),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(langChips, key = { it.code }) { l ->
                        FilterChip(
                            selected = l.code in selectedLangs,
                            onClick = {
                                vm.setLanguages(if (l.code in selectedLangs) selectedLangs - l.code else selectedLangs + l.code)
                            },
                            label = { Text(l.name, maxLines = 1) },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it.take(60) },
                singleLine = true,
                placeholder = { Text(stringResource(I18nR.string.au12_tvui_countries_search)) },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                if (greece) {
                    item(key = "extra:playlists") {
                        ExtraSwitchRow(
                            stringResource(I18nR.string.au13_tvextra_playlists_title),
                            stringResource(I18nR.string.au13_tvextra_playlists_summary),
                            extraPlaylists,
                        ) { vm.setExtraPlaylists(it) }
                    }
                    item(key = "extra:epg") {
                        ExtraSwitchRow(
                            stringResource(I18nR.string.au13_tvextra_epg_title),
                            stringResource(I18nR.string.au13_tvextra_epg_summary),
                            epgOn,
                        ) { vm.setEpg(it) }
                    }
                }
                items(shown, key = { it.code }) { c ->
                    val isSel = c.code in selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(value = isSel, role = Role.Checkbox) { vm.setCountries(if (it) selected + c.code else selected - c.code) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isSel, onCheckedChange = null)
                        Text(c.flag, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 12.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                stringResource(I18nR.string.au12_tvui_channel_count, c.channelCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "Keep playing in the background"; asks for the notification permission (Android 13+) when it is switched on */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvPlaybackSheet(vm: TvViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keep by vm.keepInBackground.collectAsStateWithLifecycle()
    val autoCheckUrls by vm.autoCheckUrls.collectAsStateWithLifecycle()
    val intervalHours by vm.urlCheckIntervalHours.collectAsStateWithLifecycle()
    val lastUrlCheckAt by vm.lastUrlCheckAt.collectAsStateWithLifecycle()
    val lastUrlCheckUpdated by vm.lastUrlCheckUpdated.collectAsStateWithLifecycle()
    val checkingUrls by vm.checkingUrls.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    TelosBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                stringResource(I18nR.string.au15_tvbg_menu_playback),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val pipOnLeave = remember {
                mutableStateOf(
                    de.mm20.launcher2.comms.media.video.VideoPrefs.pipOnLeave(
                        context,
                        de.mm20.launcher2.comms.media.video.VideoPrefs.PIP_TV,
                    )
                )
            }
            ExtraSwitchRow(
                stringResource(I18nR.string.au_media_pip_on_leave),
                stringResource(I18nR.string.au_media_pip_on_leave_summary),
                pipOnLeave.value,
            ) {
                pipOnLeave.value = it
                de.mm20.launcher2.comms.media.video.VideoPrefs.setPipOnLeave(
                    context,
                    de.mm20.launcher2.comms.media.video.VideoPrefs.PIP_TV,
                    it,
                )
            }
            val sortUsage by vm.sortFavoritesByUsage.collectAsStateWithLifecycle()
            ExtraSwitchRow(
                stringResource(I18nR.string.au_tv_sort_favorites_usage),
                stringResource(I18nR.string.au_tv_sort_favorites_usage_summary),
                sortUsage,
            ) { vm.setSortFavoritesByUsage(it) }
            ExtraSwitchRow(
                stringResource(I18nR.string.au15_tvbg_title),
                stringResource(I18nR.string.au15_tvbg_summary),
                keep,
            ) { on ->
                vm.setKeepInBackground(on)
                if (on && de.mm20.launcher2.comms.tv.TvBackgroundPolicy.needsNotificationPermission(
                        android.os.Build.VERSION.SDK_INT,
                        androidx.core.content.ContextCompat.checkSelfPermission(
                            context, android.Manifest.permission.POST_NOTIFICATIONS
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED,
                    )
                ) {
                    permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            ExtraSwitchRow(
                stringResource(I18nR.string.tv_auto_check_urls),
                stringResource(I18nR.string.tv_auto_check_urls_summary),
                autoCheckUrls,
            ) { vm.setAutoCheckUrls(it) }
            if (autoCheckUrls) {
                var intervalExpanded by remember { mutableStateOf(false) }
                val intervals = listOf(3, 6, 12, 24)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { intervalExpanded = true }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(I18nR.string.media_url_check_interval),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Box {
                        TextButton(onClick = { intervalExpanded = true }) {
                            Text(stringResource(I18nR.string.media_url_check_every_hours, intervalHours))
                        }
                        TelosDropdownMenu(expanded = intervalExpanded, onDismissRequest = { intervalExpanded = false }) {
                            intervals.forEach { hours ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(I18nR.string.media_url_check_every_hours, hours)) },
                                    onClick = {
                                        vm.setUrlCheckIntervalHours(hours)
                                        intervalExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
            val lastCheckSummary = when {
                checkingUrls -> stringResource(I18nR.string.media_url_check_running)
                lastUrlCheckAt > 0L -> {
                    val rel = DateUtils.getRelativeTimeSpanString(
                        lastUrlCheckAt,
                        System.currentTimeMillis(),
                        DateUtils.MINUTE_IN_MILLIS,
                    ).toString()
                    if (lastUrlCheckUpdated > 0) {
                        stringResource(I18nR.string.media_url_check_last_updated, rel, lastUrlCheckUpdated)
                    } else {
                        stringResource(I18nR.string.media_url_check_last, rel)
                    }
                }
                else -> stringResource(I18nR.string.tv_auto_check_urls_summary)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !checkingUrls) {
                        scope.launch {
                            val updated = vm.checkChannelUrlsNow()
                            if (updated >= 0) {
                                val text = if (updated > 0) {
                                    context.getString(I18nR.string.media_url_check_updated, updated)
                                } else {
                                    context.getString(I18nR.string.media_url_check_up_to_date)
                                }
                                Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(I18nR.string.tv_check_urls_now), style = MaterialTheme.typography.bodyLarge)
                    Text(lastCheckSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (checkingUrls) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

@Composable
private fun ExtraSwitchRow(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@StringRes
private fun TvSaveResult.messageRes(): Int? = when (this) {
    TvSaveResult.SAVED -> null
    TvSaveResult.INVALID_NAME -> I18nR.string.au11_tvdata_save_invalid_name
    TvSaveResult.INVALID_STREAM_URL -> I18nR.string.au11_tvdata_save_invalid_url
    TvSaveResult.INVALID_LOGO_URL -> I18nR.string.au11_tvdata_save_invalid_logo
    TvSaveResult.DUPLICATE_URL -> I18nR.string.au11_tvdata_save_duplicate
    TvSaveResult.LIMIT_REACHED -> I18nR.string.au11_tvdata_save_limit
    else -> null
}

@Composable
private fun TvChannelDialog(vm: TvViewModel, channel: TvChannel?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(channel?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(channel?.streams?.firstOrNull()?.url.orEmpty()) }
    var logo by rememberSaveable { mutableStateOf(channel?.logoUrl.orEmpty()) }
    var group by rememberSaveable { mutableStateOf(channel?.group.orEmpty()) }
    var error by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        title = {
            TelosCyberHeading {
                Text(stringResource(if (channel == null) I18nR.string.au12_tvui_add_channel else I18nR.string.au12_tvui_edit_channel))
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it.take(120) }, singleLine = true,
                    label = { Text(stringResource(I18nR.string.au12_tvui_field_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    url, { url = it.take(2048) }, singleLine = true,
                    label = { Text(stringResource(I18nR.string.au12_tvui_field_stream)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    logo, { logo = it.take(2048) }, singleLine = true,
                    label = { Text(stringResource(I18nR.string.au12_tvui_field_logo)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    group, { group = it.take(60) }, singleLine = true,
                    label = { Text(stringResource(I18nR.string.au12_tvui_field_group)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val r = vm.saveCustom(channel?.id.orEmpty(), name, url, logo, group)
                        busy = false
                        val res = r.messageRes()
                        if (res == null) onDismiss() else error = res
                    }
                },
            ) { Text(stringResource(I18nR.string.hc_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}
