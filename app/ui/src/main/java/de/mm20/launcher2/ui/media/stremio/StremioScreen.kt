package de.mm20.launcher2.ui.media.stremio

import de.mm20.launcher2.ui.media.MediaTabButton
import kotlinx.coroutines.flow.first
import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import de.mm20.launcher2.comms.stremio.Addon
import de.mm20.launcher2.comms.stremio.MetaPreview
import de.mm20.launcher2.comms.stremio.StremioAddons
import de.mm20.launcher2.comms.stremio.StremioLibrary
import de.mm20.launcher2.ui.media.MediaFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

/**
 * The Stremio space of Telos Media: a client for Stremio add-ons (catalogs, search, detail pages, streams), with a
 * local library and a "continue watching" shelf. It is Telos' own implementation of the open add-on protocol and
 * is not affiliated with Stremio. Telos ships no add-on; what an add-on offers is the add-on's responsibility.
 */
@Composable
fun StremioScreen(
    initialAddon: String? = null,
    addonRequestId: Long = 0L,
    initialDetailType: String? = null,
    initialDetailId: String? = null,
    initialProgress: de.mm20.launcher2.comms.stremio.WatchProgress? = null,
    onProgressConsumed: () -> Unit = {},
    initialPreview: de.mm20.launcher2.comms.stremio.MetaPreview? = null,
    onPreviewConsumed: () -> Unit = {},
) {
    val vm: StremioViewModel = viewModel()
    val accepted by vm.noticeAccepted.collectAsStateWithLifecycle()
    val addons by vm.addons.collectAsStateWithLifecycle()
    val detail by vm.detail.collectAsStateWithLifecycle()
    val streams by vm.streams.collectAsStateWithLifecycle()
    var showCacheSettings by remember { mutableStateOf(false) }
    if (showCacheSettings) StremioPlaybackSheet(cacheOnly = true) { showCacheSettings = false }
    var showPlaybackSettings by remember { mutableStateOf(false) }
    if (showPlaybackSettings) StremioPlaybackSheet { showPlaybackSettings = false }
    var showActions by remember { mutableStateOf(false) }
    var showNetworkRules by remember { mutableStateOf(false) }
    var showAddons by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var showTrakt by remember { mutableStateOf(false) }
    var showProfiles by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    val email by vm.accountEmail.collectAsStateWithLifecycle()
    val resumeHistory by vm.progressHistory.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val backupLibrary: StremioLibrary = org.koin.compose.koinInject()
    val backupJobs = rememberCoroutineScope()
    var backupScope by remember { mutableStateOf<StremioLibrary.BackupScope?>(null) }
    var backupProfile by remember { mutableStateOf("") }
    var backupSignedIn by remember { mutableStateOf(false) }
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val selected = backupScope
        backupScope = null
        if (uri != null && selected != null) backupJobs.launch {
            val ok = try {
                val bytes = backupLibrary.exportBackup(selected)
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("Cannot open backup") }
                true
            } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { false }
            Toast.makeText(context, if (ok) I18nR.string.backup_complete else I18nR.string.hc_export_failed, Toast.LENGTH_LONG).show()
        }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val selected = backupScope
        backupScope = null
        if (uri != null && selected != null) backupJobs.launch {
            val ok = try {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            check(out.size() + count <= 4 * 1024 * 1024)
                            out.write(buffer, 0, count)
                        }
                        out.toByteArray()
                    } ?: error("Cannot open backup")
                }
                backupLibrary.importBackup(selected, bytes)
                true
            } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { false }
            Toast.makeText(context, if (ok) I18nR.string.restore_complete else I18nR.string.hc_failed_try_again, Toast.LENGTH_LONG).show()
        }
    }
    if (showBackup) androidx.compose.material3.AlertDialog(
        onDismissRequest = { showBackup = false; backupScope = null },
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.au22_stremio_label) + " · " + stringResource(I18nR.string.preference_screen_backup)) } },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(backupProfile)
            Text(stringResource(I18nR.string.au22_stremio_library) + " · " + stringResource(I18nR.string.au22_stremio_history))
            Text(stringResource(I18nR.string.snapshot_unencrypted), color = MaterialTheme.colorScheme.error)
            if (backupSignedIn) Text(stringResource(I18nR.string.au22_stremio_account_intro))
            TextButton(onClick = {
                showBackup = false
                exportBackup.launch("telos-stremio.json")
            }) { Text(stringResource(I18nR.string.hc_export_backup)) }
            TextButton(onClick = {
                showBackup = false
                importBackup.launch(arrayOf("application/json", "text/plain"))
            }) { Text(stringResource(I18nR.string.hc_restore_backup) + " · " + stringResource(I18nR.string.pdft_tool_merge)) }
        } },
        confirmButton = { TextButton(onClick = { showBackup = false; backupScope = null }) { Text(stringResource(I18nR.string.hc_close)) } },
    )
    val lockSettings: de.mm20.launcher2.preferences.applock.AppLockSettings = org.koin.compose.koinInject()
    suspend fun sharedAccessAllowed(): Boolean {
        val enabled = lockSettings.enabled.first()
        val lockedTabs = lockSettings.lockedVirtualAppTabs.first()
        val lockedApps = lockSettings.lockedVirtualApps.first()
        return de.mm20.launcher2.ui.media.hub.canUseMediaSource(
            enabled, lockedTabs, lockedApps, "media_stremio", "telos_stremio_app",
        )
    }
    androidx.compose.runtime.LaunchedEffect(initialPreview, accepted) {
        val preview = initialPreview ?: return@LaunchedEffect
        if (accepted) {
            if (sharedAccessAllowed()) vm.open(preview)
            onPreviewConsumed()
        }
    }
    androidx.compose.runtime.LaunchedEffect(initialProgress, accepted, resumeHistory) {
        val requested = initialProgress ?: return@LaunchedEffect
        if (accepted) {
            // Use the current profile's matching entry, never stale data from another account.
            resumeHistory.takeIf { sharedAccessAllowed() && !de.mm20.launcher2.comms.media.video.VideoPrefs.privateMode(context) }?.firstOrNull {
                it.type == requested.type && it.id == requested.id && it.videoId == requested.videoId
            }?.let(vm::openProgress)
            onProgressConsumed()
        }
    }
    androidx.compose.runtime.LaunchedEffect(addonRequestId, initialAddon, initialDetailType, initialDetailId) {
        val fromLink = initialAddon?.let { de.mm20.launcher2.comms.stremio.StremioProtocol.parseDeepLink(it) }
        val type = initialDetailType?.trim().orEmpty().ifBlank {
            (fromLink as? de.mm20.launcher2.comms.stremio.StremioDeepLink.Detail)?.type.orEmpty()
        }
        val id = initialDetailId?.trim().orEmpty().ifBlank {
            (fromLink as? de.mm20.launcher2.comms.stremio.StremioDeepLink.Detail)?.id.orEmpty()
        }
        if (type.isNotBlank() && id.isNotBlank()) {
            vm.acceptNotice(false)
            vm.open(de.mm20.launcher2.comms.stremio.MetaPreview(id = id, type = type, name = id))
            return@LaunchedEffect
        }
        val url = (fromLink as? de.mm20.launcher2.comms.stremio.StremioDeepLink.AddonInstall)?.url
            ?: initialAddon?.trim().orEmpty()
        if (url.isBlank()) return@LaunchedEffect
        vm.acceptNotice(false)
        showAddons = true
        vm.addAddon(url) { }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle, vm) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vm.refreshAccounts(context, force = true)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    if (showNetworkRules) androidx.compose.material3.AlertDialog(
        onDismissRequest = { showNetworkRules = false },
        title = { TelosCyberHeading {  Text(stringResource(I18nR.string.dl_settings_rules))  } },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            de.mm20.launcher2.ui.downloads.TransferNetworkPreferences("torrent")
        } },
        confirmButton = { TextButton(onClick = { showNetworkRules = false }) { Text(stringResource(I18nR.string.hc_close)) } },
    )
    MediaFrame(stringResource(I18nR.string.au22_stremio_label), actions = {
        if (accepted) IconButton(onClick = { showAddons = true }) {
            Icon(painterResource(BaseR.drawable.extension_24px), contentDescription = stringResource(I18nR.string.au22_stremio_addons))
        }
        Box {
            IconButton(onClick = { showActions = true }) {
                Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.hc_more))
            }
            androidx.compose.material3.DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.settings)) },
                    onClick = { showActions = false; showPlaybackSettings = true },
                )
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.stremio_http_cache)) },
                    onClick = { showActions = false; showCacheSettings = true },
                )
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.dl_settings_rules)) },
                    onClick = { showActions = false; showNetworkRules = true },
                )
                if (accepted) androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.preference_screen_backup)) },
                    onClick = {
                        showActions = false
                        backupJobs.launch {
                            try {
                                val selected = backupLibrary.backupScope()
                                backupScope = selected
                                backupProfile = selected.profile ?: context.getString(I18nR.string.au22_stremio_profile_anonymous)
                                backupSignedIn = selected.signedIn
                                showBackup = true
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_LONG).show() }
                        }
                    },
                )
                if (email != null) androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.au22_stremio_account)) },
                    onClick = { showActions = false; showAccount = true },
                )
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.au7_trakt_title)) },
                    onClick = { showActions = false; showTrakt = true },
                )
                if (accepted) androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.au22_stremio_addons)) },
                    onClick = { showActions = false; showAddons = true },
                )
                StremioServerStatusMenuItem(menuOpen = showActions)
                if (email == null) StremioProfilesMenuItems(vm, onCloseMenu = { showActions = false }, onShowSheet = { showProfiles = true })
            }
        }
    }) {
        Box(Modifier.fillMaxSize()) {
            when {
                !accepted -> NoticeCard(onAccept = { installDefaults -> vm.acceptNotice(installDefaults) })
                addons.isEmpty() -> EmptyAddons(vm)
                else -> StremioHome(vm)
            }
            detail?.let { d ->
                DetailPage(vm, d)
            }
        }
    }

    if (showAccount && email != null) AccountSheet(vm) { showAccount = false }
    if (showTrakt) de.mm20.launcher2.ui.media.video.TraktDialog {
        showTrakt = false
        vm.refreshAccounts(context, force = true)
    }
    if (showAddons && accepted) AddonsSheet(vm, onDismiss = { showAddons = false })
    if (showProfiles && email == null) StremioProfilesDialog(vm) { showProfiles = false }
    streams?.let { s -> StreamsSheet(vm, s) }
}

@Composable
private fun NoticeCard(onAccept: (Boolean) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.Center) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(I18nR.string.au22_stremio_notice_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(I18nR.string.au22_stremio_notice_text), style = MaterialTheme.typography.bodyMedium)

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "⚠️ Privacy & P2P Stream Warning",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            "Community add-ons (OpenSubtitles v3, TorrentsDB, Cinemata, Torrentio, Comet, TMDB) retrieve video streams directly from peer-to-peer (P2P) networks. Streaming P2P torrents exposes your public IP address on the swarm and may stream copyrighted content.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            "Recommendation: Protect your network privacy by using Proton VPN (available in Telos Store) or turning on Tor Onion Routing in Telos Network.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(context, de.mm20.launcher2.ui.settings.SettingsActivity::class.java).apply {
                                putExtra(de.mm20.launcher2.ui.settings.SettingsActivity.EXTRA_ROUTE, de.mm20.launcher2.ui.settings.SettingsActivity.ROUTE_STORE)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Proton VPN")
                    }
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(context, de.mm20.launcher2.ui.settings.SettingsActivity::class.java).apply {
                                putExtra(de.mm20.launcher2.ui.settings.SettingsActivity.EXTRA_ROUTE, de.mm20.launcher2.ui.settings.SettingsActivity.ROUTE_NETWORK)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Network / Tor")
                    }
                }

                Button(
                    onClick = { onAccept(true) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Enable Recommended Addons & Continue")
                }

                OutlinedButton(
                    onClick = { onAccept(false) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Continue Without Addons")
                }
            }
        }
    }
}

@Composable
private fun EmptyAddons(vm: StremioViewModel) {
    var showDirectory by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(I18nR.string.au22_stremio_empty), style = MaterialTheme.typography.bodyLarge)
        AddAddonForm(vm, showSuggestion = true)
        OutlinedButton(onClick = { showDirectory = true; vm.loadDirectory() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(I18nR.string.au22_stremio_directory))
        }
        AccountSection(vm)
    }
    if (showDirectory) DirectorySheet(vm, onDismiss = { showDirectory = false })
}

@Composable
private fun AddAddonForm(vm: StremioViewModel, showSuggestion: Boolean) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun add(input: String) {
        busy = true
        error = null
        vm.addAddon(input) { result ->
            busy = false
            if (result == null) text = "" else error = result
        }
    }
    val shownError = error
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(I18nR.string.au22_stremio_addon_address)) },
            placeholder = { Text(stringResource(I18nR.string.au22_stremio_addon_address_hint)) },
            singleLine = true,
            isError = error != null,
            supportingText = if (shownError != null) { { Text(shownError) } } else null,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { add(text) }, enabled = text.isNotBlank() && !busy) { Text(stringResource(I18nR.string.au22_stremio_add_addon)) }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        if (showSuggestion) {
            OutlinedButton(onClick = { add(StremioAddons.CINEMETA) }, enabled = !busy) {
                Text(stringResource(I18nR.string.au22_stremio_add_cinemeta))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun StremioHome(vm: StremioViewModel) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    val searchRows by vm.searchRows.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val watching by vm.watching.collectAsStateWithLifecycle()
    val history by vm.progressHistory.collectAsStateWithLifecycle()
    val upcoming by vm.upcoming.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    var tab by de.mm20.launcher2.ui.component.rememberPersistentUiState("stremio.tab", 0)
    val tabHistory = rememberVirtualTabHistory(tab) { tab = it }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }

    var yearFilter by rememberSaveable { mutableStateOf("All") }
    var typeFilter by rememberSaveable { mutableStateOf("All") }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val posterMin = de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy.mediaPosterMinDp(maxWidth.value).dp
    Column(Modifier.fillMaxSize()) {
        StremioBrowseControls(
            tab = tab,
            onTab = { tabHistory.select(it) },
            query = query,
            onQuery = vm::setQuery,
            searchExpanded = searchExpanded,
            onSearchExpanded = { searchExpanded = it },
            yearFilter = yearFilter,
            onYearFilter = { yearFilter = it },
            typeFilter = typeFilter,
            onTypeFilter = { typeFilter = it }
        )
        when (tab) {
            0 -> {
                val shown = if (query.isBlank()) rows else searchRows
                val filtered = remember(shown, yearFilter, typeFilter) {
                    shown.map { row ->
                        val items = row.items?.filter { m ->
                            val matchYear = when (yearFilter) {
                                "All" -> true
                                "2020s" -> m.releaseInfo?.contains(Regex("202[0-9]")) == true
                                "2010s" -> m.releaseInfo?.contains(Regex("201[0-9]")) == true
                                else -> m.releaseInfo?.contains(yearFilter) == true
                            }
                            val matchType = when (typeFilter) {
                                "All" -> true
                                "Movies" -> m.type == "movie"
                                "Series" -> m.type == "series"
                                else -> true
                            }
                            matchYear && matchType
                        }
                        row.copy(items = items)
                    }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxSize()) {
                    if (query.isBlank() && watching.isNotEmpty()) item(key = "continue") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RowTitle(stringResource(I18nR.string.au22_stremio_continue))
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(watching, key = { it.id }) { p ->
                                    val resume = remember(p.positionMs, p.durationMs, p.resumePercent) {
                                        de.mm20.launcher2.comms.stremio.StremioProgressState.resumeUi(
                                            p.positionMs, p.durationMs, p.resumePercent,
                                        )
                                    }
                                    val remainingMinutes = remember(resume?.remainingMs) {
                                        resume?.remainingMs?.let { left ->
                                            ((left + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                                        }
                                    }
                                    val remainingCaption = when {
                                        remainingMinutes != null && remainingMinutes >= 60 ->
                                            stringResource(I18nR.string.au22_stremio_remaining_hm, remainingMinutes / 60, remainingMinutes % 60)
                                        remainingMinutes != null ->
                                            stringResource(I18nR.string.au22_stremio_remaining_min, remainingMinutes)
                                        resume?.percent != null ->
                                            stringResource(I18nR.string.au22_stremio_percent, resume.percent)
                                        else -> null
                                    }
                                    val caption = remember(p.videoTitle, remainingCaption) {
                                        listOfNotNull(p.videoTitle.takeIf { it.isNotBlank() }, remainingCaption)
                                            .joinToString("\n").ifBlank { null }
                                    }
                                    Poster(
                                        vm, MetaPreview(p.id, p.type, p.name, p.poster),
                                        caption = caption,
                                        progress = resume?.fraction,
                                        onClick = { vm.openProgress(p) },
                                        tileWidth = posterMin,
                                    )
                                }
                            }
                        }
                    }
                    items(filtered, key = { it.key }) { row ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RowTitle(row.title)
                            val list = row.items
                            if (list == null) {
                                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                            } else if (list.isEmpty()) {
                                Text(stringResource(I18nR.string.au22_stremio_no_results), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                            } else {
                                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(list, key = { it.id }) { m -> Poster(vm, m, onClick = { vm.open(m) }, tileWidth = posterMin) }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                if (saved.isEmpty()) {
                    Text(stringResource(I18nR.string.au22_stremio_library_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(posterMin),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        gridItems(saved, key = { it.id }) { e -> Poster(vm, MetaPreview(e.id, e.type, e.name, e.poster), onClick = { vm.openSaved(e) }, fillWidth = true) }
                    }
                }
            }
            3 -> StremioDiscover(vm)
            else -> {
                StremioWatchedCalendar(vm = vm, history = history, upcoming = upcoming)
            }
        }
    }
    }
}

@Composable
private fun StremioWatchedCalendar(
    vm: StremioViewModel,
    history: List<de.mm20.launcher2.comms.stremio.WatchProgress>,
    upcoming: List<UpcomingItem>,
) {
    val formatter = remember { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()) }
    val sortedHistory = remember(history) { history.sortedByDescending { it.watchedAt } }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(BaseR.drawable.schedule_24px),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(I18nR.string.au22_stremio_calendar), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (upcoming.isNotEmpty()) {
                item(key = "upcoming-header") {
                    Text(stringResource(I18nR.string.au22_stremio_upcoming), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                items(upcoming, key = { "u_${it.id}_${it.released}_${it.episodeTitle}" }) { u ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { vm.openSaved(de.mm20.launcher2.comms.stremio.LibraryEntry("series", u.id, u.name, u.poster, 0L)) },
                        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(u.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(u.episodeTitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            Text(u.released.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item(key = "history-header") {
                Text(stringResource(I18nR.string.au22_stremio_history), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            }
            if (sortedHistory.isEmpty()) {
                item(key = "history-empty") {
                    Text(stringResource(I18nR.string.au22_stremio_history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(sortedHistory, key = { "${it.id}_${it.watchedAt}" }) { p ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { vm.openProgress(p) },
                        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                if (p.videoTitle.isNotBlank()) {
                                    Text(p.videoTitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(
                                    stringResource(I18nR.string.au22_stremio_watched_on, formatter.format(java.util.Date(p.watchedAt))),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (p.completed) {
                                Icon(
                                    painter = painterResource(BaseR.drawable.task_alt_24px),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CyberTechStremioTabStrip(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = remember {
        listOf(
            Triple(0, BaseR.drawable.movie_24px, I18nR.string.au22_stremio_home),
            Triple(1, BaseR.drawable.video_library_24px, I18nR.string.au22_stremio_library),
            Triple(3, BaseR.drawable.search_24px, I18nR.string.au22_stremio_discover),
            Triple(2, BaseR.drawable.schedule_24px, I18nR.string.au22_stremio_calendar),
        )
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { (index, iconRes, labelRes) ->
            MediaTabButton(
                index = index,
                iconRes = iconRes,
                labelRes = labelRes,
                selected = selectedTab == index,
                selectedBorderWidth = 2.dp,
                horizontalPadding = 4.dp,
                verticalPadding = 12.dp,
                modifier = Modifier.weight(1f),
                showLabel = false,
            ) { onTabSelected(index) }
        }
    }
}

@Composable
private fun CyberTechFilterDropdown(
    label: String,
    options: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            modifier = Modifier.heightIn(min = 48.dp).clickable { expanded = true },
            shape = RoundedCornerShape(21.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = TelosCyber.NeonCyan,
            border = androidx.compose.foundation.BorderStroke(1.dp, TelosCyber.NeonCyan.copy(alpha = 0.5f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    painter = painterResource(BaseR.drawable.arrow_drop_down_24px),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = TelosCyber.NeonCyan
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(de.mm20.launcher2.ui.component.virtualAppPopup())
        ) {
            options.forEach { item ->
                val id = item.first
                val optionLabel = item.second
                DropdownMenuItem(
                    text = {
                        Text(
                            text = optionLabel,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    onClick = {
                        onSelect(id)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** Home/Library/Calendar and search share one row, even with large fonts and narrow windows. */
@Composable
internal fun StremioBrowseControls(
    tab: Int, onTab: (Int) -> Unit, query: String, onQuery: (String) -> Unit,
    searchExpanded: Boolean, onSearchExpanded: (Boolean) -> Unit,
    yearFilter: String, onYearFilter: (String) -> Unit,
    typeFilter: String, onTypeFilter: (String) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                CyberTechStremioTabStrip(selectedTab = tab, onTabSelected = onTab)
            }
            if (tab == 0 && !searchExpanded && query.isBlank()) {
                val shape = RoundedCornerShape(12.dp)
                val borderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                val containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)

                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .clip(shape)
                        .background(containerColor)
                        .telosTechCard(
                            borderColor = borderColor,
                            shape = shape,
                            borderWidth = 1.dp,
                            alpha = 0.4f,
                        )
                        .clickable { onSearchExpanded(true) }
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(BaseR.drawable.search_24px),
                        contentDescription = stringResource(I18nR.string.hc_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (tab == 0) {
            if (searchExpanded || query.isNotBlank()) {
                de.mm20.launcher2.ui.media.MediaSearchBar(
                    value = query,
                    onValueChange = onQuery,
                    placeholder = stringResource(I18nR.string.au22_stremio_search_hint),
                    expanded = true,
                    onClose = { onQuery(""); onSearchExpanded(false) },
                    autoFocus = false
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val typeLabel = when (typeFilter) {
                    "Movies" -> stringResource(I18nR.string.au22_stremio_type_movie)
                    "Series" -> stringResource(I18nR.string.au22_stremio_type_series)
                    else -> stringResource(I18nR.string.au22_stremio_filter_all)
                }
                CyberTechFilterDropdown(
                    label = typeLabel,
                    options = listOf(
                        "All" to stringResource(I18nR.string.au22_stremio_filter_all),
                        "Movies" to stringResource(I18nR.string.au22_stremio_type_movie),
                        "Series" to stringResource(I18nR.string.au22_stremio_type_series),
                    ),
                    selectedId = typeFilter,
                    onSelect = onTypeFilter,
                )

                val yearLabel = if (yearFilter == "All") stringResource(I18nR.string.au22_stremio_filter_all) else yearFilter
                CyberTechFilterDropdown(
                    label = yearLabel,
                    options = listOf(
                        "All" to stringResource(I18nR.string.au22_stremio_filter_all),
                        "2020s" to "2020s",
                        "2010s" to "2010s",
                        "2026" to "2026",
                        "2025" to "2025",
                        "2024" to "2024",
                    ),
                    selectedId = yearFilter,
                    onSelect = onYearFilter,
                )
            }
        }
    }
}

@Composable
private fun StremioDiscover(vm: StremioViewModel) {
    var type by rememberSaveable { mutableStateOf("movie") }
    var sort by rememberSaveable { mutableStateOf("popular") }
    var year by rememberSaveable { mutableStateOf("All") }
    var genre by rememberSaveable { mutableStateOf("All") }
    var traktOnly by rememberSaveable { mutableStateOf(false) }
    val items by vm.discover.collectAsStateWithLifecycle()
    val addons by vm.addons.collectAsStateWithLifecycle()
    val genres = remember(type, addons) { vm.discoverGenres(type) }
    LaunchedEffect(type, sort, year, genre, traktOnly) {
        vm.loadDiscover(type, sort, genre, year, traktOnly)
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val typeLabel = if (type == "series") stringResource(I18nR.string.au22_stremio_type_series) else stringResource(I18nR.string.au22_stremio_type_movie)
            CyberTechFilterDropdown(
                label = typeLabel,
                options = listOf(
                    "movie" to stringResource(I18nR.string.au22_stremio_type_movie),
                    "series" to stringResource(I18nR.string.au22_stremio_type_series),
                ),
                selectedId = type,
                onSelect = { type = it }
            )

            val sortLabel = when (sort) {
                "new" -> stringResource(I18nR.string.au22_stremio_sort_new)
                "trending" -> stringResource(I18nR.string.au22_stremio_sort_trending)
                "featured" -> stringResource(I18nR.string.au22_stremio_sort_featured)
                else -> stringResource(I18nR.string.au22_stremio_sort_popular)
            }
            CyberTechFilterDropdown(
                label = sortLabel,
                options = listOf(
                    "popular" to stringResource(I18nR.string.au22_stremio_sort_popular),
                    "trending" to stringResource(I18nR.string.au22_stremio_sort_trending),
                    "new" to stringResource(I18nR.string.au22_stremio_sort_new),
                    "featured" to stringResource(I18nR.string.au22_stremio_sort_featured),
                ),
                selectedId = sort,
                onSelect = { sort = it }
            )

            val yearLabel = if (year == "All") stringResource(I18nR.string.au22_stremio_filter_all) else year
            val allLabel = stringResource(I18nR.string.au22_stremio_filter_all)
            val yearOptions = remember(allLabel) {
                val list = mutableListOf<Pair<String, String>>()
                list.add("All" to allLabel)
                for (y in 2026 downTo 2018) {
                    list.add(y.toString() to y.toString())
                }
                list
            }
            CyberTechFilterDropdown(
                label = yearLabel,
                options = yearOptions,
                selectedId = year,
                onSelect = { year = it }
            )

            if (genres.isNotEmpty()) {
                val genreLabel = if (genre == "All") stringResource(I18nR.string.au22_stremio_genre_all) else genre
                val genreAllLabel = stringResource(I18nR.string.au22_stremio_genre_all)
                val genreOptions = remember(genres, genreAllLabel) {
                    val list = mutableListOf<Pair<String, String>>()
                    list.add("All" to genreAllLabel)
                    for (g in genres.take(24)) {
                        list.add(g to g)
                    }
                    list
                }
                CyberTechFilterDropdown(
                    label = genreLabel,
                    options = genreOptions,
                    selectedId = genre,
                    onSelect = { genre = it }
                )
            }
        }

        val list = items
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Text(stringResource(I18nR.string.au22_stremio_no_results), modifier = Modifier.padding(16.dp))
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val posterMin = de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy.mediaPosterMinDp(maxWidth.value).dp
                LazyVerticalGrid(
                columns = GridCells.Adaptive(posterMin),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                gridItems(list, key = { it.id }) { m -> Poster(vm, m, onClick = { vm.open(m) }, fillWidth = true) }
            }
            }
        }
    }
}

@Composable
internal fun RowTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
internal fun Poster(
    vm: StremioViewModel,
    item: MetaPreview,
    onClick: () -> Unit,
    caption: String? = null,
    fillWidth: Boolean = false,
    progress: Float? = null,
    tileWidth: Dp = 112.dp,
) {
    val ratio = when (item.posterShape) {
        "landscape" -> 1.77f
        "square" -> 1f
        else -> 0.675f
    }
    val posterInteraction = remember { MutableInteractionSource() }
    Column(
        (if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(if (ratio > 1f) tileWidth * 1.6f else tileWidth))
            .clickable(interactionSource = posterInteraction, indication = LocalIndication.current, onClick = onClick)
            .focusable(interactionSource = posterInteraction),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(8.dp)).background(Color.Black)) {
            AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                    color = TelosCyber.NeonMagenta,
                    trackColor = Color.Black.copy(alpha = 0.45f),
                )
            }
        }
        if (item.type == "movie") WatchMark(vm, item.id)
        Text(item.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        if (caption != null) Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        else if (item.releaseInfo != null) Text(item.releaseInfo!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddonsSheet(vm: StremioViewModel, onDismiss: () -> Unit) {
    val addons by vm.addons.collectAsStateWithLifecycle()
    var showDirectory by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(I18nR.string.au22_stremio_addons), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.refreshAddons() }) { Text(stringResource(I18nR.string.au22_stremio_refresh)) }
            }
            addons.forEach { a -> AddonRow(a, onRemove = { vm.removeAddon(a.baseUrl) }) }
            AddAddonForm(vm, showSuggestion = addons.none { it.baseUrl == StremioAddons.CINEMETA })
            OutlinedButton(onClick = { showDirectory = true; vm.loadDirectory() }) { Text(stringResource(I18nR.string.au22_stremio_directory)) }
        }
    }
    if (showDirectory) DirectorySheet(vm, onDismiss = { showDirectory = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSheet(vm: StremioViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 24.dp)) {
            AccountSection(vm)
        }
    }
}

/** Sign in to a Stremio account to keep add-ons, library and continue watching in step with it */
@Composable
private fun AccountSection(vm: StremioViewModel) {
    val context = LocalContext.current
    val email by vm.accountEmail.collectAsStateWithLifecycle()
    val busy by vm.accountBusy.collectAsStateWithLifecycle()
    var mail by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val syncedText = stringResource(I18nR.string.au22_stremio_synced)
    val shownError = error
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(I18nR.string.au22_stremio_account), style = MaterialTheme.typography.titleMedium)
            if (email != null) {
                Text(stringResource(I18nR.string.au22_stremio_signed_in, email!!), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = !busy && !working,
                        onClick = {
                            working = true
                            vm.syncNow { result ->
                                working = false
                                Toast.makeText(context, result ?: syncedText, Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text(stringResource(I18nR.string.au22_stremio_sync_now)) }
                    TextButton(enabled = !busy && !working, onClick = { vm.signOut() }) { Text(stringResource(I18nR.string.au22_stremio_sign_out)) }
                    if (busy || working) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            } else {
                Text(stringResource(I18nR.string.au22_stremio_account_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = mail, onValueChange = { mail = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(I18nR.string.au22_stremio_email)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
                )
                OutlinedTextField(
                    value = password, onValueChange = { password = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(I18nR.string.au22_stremio_password)) },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                    isError = shownError != null,
                    supportingText = if (shownError != null) { { Text(shownError) } } else null,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = mail.isNotBlank() && password.isNotEmpty() && !working,
                        onClick = {
                            working = true
                            error = null
                            vm.signIn(mail, password) { result ->
                                working = false
                                if (result == null) password = "" else error = result
                            }
                        },
                    ) { Text(stringResource(I18nR.string.au22_stremio_sign_in)) }
                    if (working) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

/** Add-ons found in the directories of installed add-ons and in Stremio's public list; they are made by others and not checked by Telos */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectorySheet(vm: StremioViewModel, onDismiss: () -> Unit) {
    val directory by vm.directory.collectAsStateWithLifecycle()
    val installed by vm.addons.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(stringResource(I18nR.string.au22_stremio_directory), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(I18nR.string.au22_stremio_directory_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            val list = directory
            if (list == null) {
                Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (list.isEmpty()) {
                Text(stringResource(I18nR.string.au22_stremio_directory_empty), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.baseUrl }) { d ->
                        val isInstalled = installed.any { it.baseUrl == d.baseUrl || it.manifest.id == d.manifest.id }
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${d.manifest.name} ${d.manifest.version}".trim(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    if (d.manifest.description.isNotBlank()) Text(d.manifest.description, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    if (d.manifest.p2p) Text(stringResource(I18nR.string.au22_stremio_p2p_warning), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                                if (isInstalled) OutlinedButton(onClick = {}, enabled = false) { Text(stringResource(I18nR.string.hf_store_installed)) }
                                else Button(onClick = { vm.installDirectory(d) }) { Text(stringResource(I18nR.string.hc_install)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddonRow(a: Addon, onRemove: () -> Unit) {
    val context = LocalContext.current
    val configureUrl = a.manifest.configurationURL?.trim()?.takeIf { it.startsWith("http") }
        ?: a.manifest.configurationRequired.takeIf { it }?.let { a.baseUrl.trimEnd('/') + "/configure" }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${a.manifest.name} ${a.manifest.version}".trim(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (a.manifest.description.isNotBlank()) Text(a.manifest.description, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (a.manifest.p2p) Text(stringResource(I18nR.string.au22_stremio_p2p_warning), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                Text(a.baseUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (configureUrl != null) {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(configureUrl)))
                    }
                }) { Text(stringResource(I18nR.string.au22_stremio_configure)) }
            }
            TextButton(onClick = onRemove) { Text(stringResource(I18nR.string.hc_remove)) }
        }
    }
}

@Composable
internal fun WatchMark(vm: StremioViewModel, id: String, videoId: String? = null, videoIds: List<String> = emptyList(), season: Int? = null, episode: Int? = null) {
    val states by vm.accountWatched.collectAsStateWithLifecycle()
    val version by vm.traktVersion.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val state = states[id]
    val progress by vm.progressHistory.collectAsStateWithLifecycle()
    val stremio = remember(state, videoId, videoIds, progress, id) {
        val local = progress.any { it.id == id && (videoId == null || it.videoId == videoId) && it.durationMs > 0 &&
            it.timeWatchedMs.toDouble() > it.durationMs * de.mm20.launcher2.comms.stremio.StremioProgressState.WATCHED_THRESHOLD }
        local || if (videoId == null) state?.movie == true else videoId in state?.episodes(videoIds).orEmpty()
    }
    val trakt = remember(id, season, episode, version) {
        de.mm20.launcher2.comms.media.video.trakt.Trakt.isWatchedId(context, id, season, episode)
    }
    if (stremio || trakt) {
        val sources = listOfNotNull(if (stremio) "Stremio" else null, if (trakt) "Trakt" else null).joinToString(" · ")
        Text(stringResource(I18nR.string.au22_stremio_watched_sources, sources), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 4.dp))
    }
}
