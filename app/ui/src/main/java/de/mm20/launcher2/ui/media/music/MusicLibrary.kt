package de.mm20.launcher2.ui.media.music

import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween

import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import de.mm20.launcher2.ui.common.share.ShareActions
import de.mm20.launcher2.ui.common.share.ShareMenuItem
import de.mm20.launcher2.ui.component.FileSelectionBar
import de.mm20.launcher2.ui.component.dragSelectList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import de.mm20.launcher2.comms.media.MusicTrack

@Composable
internal fun CyberTechMusicTabStrip(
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
internal fun TrackList(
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
internal fun GroupPage(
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
