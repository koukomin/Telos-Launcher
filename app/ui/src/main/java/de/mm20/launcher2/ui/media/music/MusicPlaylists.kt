package de.mm20.launcher2.ui.media.music

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.media.MusicTrack
import de.mm20.launcher2.comms.search.TelosSearch
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal const val MUSIC_PLAYLISTS_TAB = 4

@Serializable
internal data class LocalMusicPlaylist(val id: String, val name: String, val uris: List<String>) {
    fun <T : Any> availableTracks(tracksByUri: Map<String, T>): List<T> = uris.mapNotNull(tracksByUri::get)
}

@Composable
internal fun MusicPlaylistsPane(
    tracks: List<MusicTrack>,
    query: String,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
    miniPlayerVisible: Boolean,
    backEnabled: Boolean,
    onPlay: (List<MusicTrack>, Int) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("telos_music_playlists", Context.MODE_PRIVATE) }
    var stored by remember(prefs) { mutableStateOf<Result<List<LocalMusicPlaylist>>?>(null) }
    LaunchedEffect(prefs) {
        stored = withContext(Dispatchers.IO) {
            runCatching {
                prefs.getString("playlists", null)?.let { Json.decodeFromString<List<LocalMusicPlaylist>>(it) }.orEmpty()
            }
        }
    }
    var openedId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = backEnabled && (editing || openedId != null)) {
        if (editing) onEditingChange(false) else openedId = null
    }

    val snapshot = stored
    if (snapshot == null) {
        CircularProgressIndicator(Modifier.padding(24.dp))
        return
    }
    val playlists = snapshot.getOrNull()
    if (playlists == null) {
        Text(stringResource(I18nR.string.shortcut_label_unavailable), Modifier.padding(16.dp))
        return
    }
    fun save(updated: List<LocalMusicPlaylist>) {
        prefs.edit().putString("playlists", Json.encodeToString(updated)).apply()
        stored = Result.success(updated)
    }

    val opened = playlists.firstOrNull { it.id == openedId }
    val tracksByUri = remember(tracks) { tracks.associateBy { it.uri.toString() } }
    val contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = if (miniPlayerVisible) 96.dp else 24.dp)
    if (editing) {
        key(opened?.id) {
            PlaylistEditor(opened, tracks, tracksByUri, contentPadding, onCancel = { onEditingChange(false) }) { name, uris ->
                val updated = LocalMusicPlaylist(opened?.id ?: UUID.randomUUID().toString(), name, uris)
                save(if (opened == null) playlists + updated else playlists.map { if (it.id == updated.id) updated else it })
                openedId = updated.id
                onEditingChange(false)
            }
        }
        return
    }

    if (opened == null) {
        val results = remember(playlists, query) { TelosSearch.filter(playlists, query) { listOf(it.name) } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item { Button(onClick = { openedId = null; onEditingChange(true) }) { Text(stringResource(I18nR.string.telos_youtube_new_playlist)) } }
            if (results.isEmpty() && query.isNotBlank()) {
                item { Text(stringResource(I18nR.string.ts_no_results, query), Modifier.padding(vertical = 12.dp)) }
            }
            items(results, key = { it.id }) { playlist ->
                PlaylistRow(playlist.name, onClick = { openedId = playlist.id })
                HorizontalDivider()
            }
        }
    } else {
        val queue = remember(opened, tracksByUri) { opened.availableTracks(tracksByUri) }
        val rows = remember(queue, query) {
            TelosSearch.filter(queue.withIndex().toList(), query) { listOf(it.value.title, it.value.artist, it.value.album) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item {
                Text(opened.name, style = MaterialTheme.typography.headlineSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { openedId = null }) { Text(stringResource(I18nR.string.hc_back)) }
                    TextButton(enabled = queue.isNotEmpty(), onClick = { onPlay(queue, 0) }) { Text(stringResource(I18nR.string.hc_play)) }
                    TextButton(enabled = queue.size > 1, onClick = { onPlay(queue.shuffled(), 0) }) { Text(stringResource(I18nR.string.hc_shuffle)) }
                    TextButton(onClick = { onEditingChange(true) }) { Text(stringResource(I18nR.string.hc_edit)) }
                    TextButton(onClick = { confirmingDelete = true }) { Text(stringResource(I18nR.string.hc_delete)) }
                }
            }
            items(rows, key = { it.value.uri.toString() }) { (index, track) ->
                PlaylistRow(track.title, track.artist, onClick = { onPlay(queue, index) })
                HorizontalDivider()
            }
        }
        if (confirmingDelete) {
            AlertDialog(
                containerColor = virtualAppPopup(),
                onDismissRequest = { confirmingDelete = false },
                title = { Text(stringResource(I18nR.string.hc_remove_item_question, opened.name)) },
                confirmButton = {
                    TextButton(onClick = {
                        save(playlists.filterNot { it.id == opened.id })
                        confirmingDelete = false
                        openedId = null
                    }) { Text(stringResource(I18nR.string.hc_delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmingDelete = false }) { Text(stringResource(I18nR.string.hc_cancel)) }
                },
            )
        }
    }
}

@Composable
private fun PlaylistEditor(
    playlist: LocalMusicPlaylist?,
    tracks: List<MusicTrack>,
    tracksByUri: Map<String, MusicTrack>,
    padding: PaddingValues,
    onCancel: () -> Unit,
    onSave: (String, List<String>) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(playlist?.name.orEmpty()) }
    var selected by rememberSaveable { mutableStateOf(ArrayList(playlist?.uris.orEmpty())) }
    var search by rememberSaveable { mutableStateOf("") }
    var showSelected by rememberSaveable { mutableStateOf(false) }
    val results = remember(tracks, search) {
        TelosSearch.filter(tracks, search) { listOf(it.title, it.artist, it.album) }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        item(key = "editor") {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(I18nR.string.telos_youtube_playlist_name)) },
                singleLine = true,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), selected.toList()) }) {
                    Text(stringResource(I18nR.string.hc_save))
                }
                TextButton(onClick = onCancel) { Text(stringResource(I18nR.string.hc_cancel)) }
                TextButton(onClick = { showSelected = !showSelected }) {
                    Text(if (showSelected) stringResource(I18nR.string.au_music_tab_songs)
                        else stringResource(I18nR.string.pdft_selected_count, selected.size))
                }
            }
            if (!showSelected) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(I18nR.string.tsm_search_music)) },
                    singleLine = true,
                )
            }
        }
        if (showSelected) {
            items(selected, key = { it }) { uri ->
                val track = tracksByUri[uri]
                val index = selected.indexOf(uri)
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(track?.title ?: stringResource(I18nR.string.shortcut_label_unavailable))
                    if (track != null) Text(track.artist, style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(enabled = index > 0, onClick = { selected = selected.move(index, index - 1) }) {
                            Text(stringResource(I18nR.string.pdft_move_up))
                        }
                        TextButton(enabled = index >= 0 && index < selected.lastIndex, onClick = { selected = selected.move(index, index + 1) }) {
                            Text(stringResource(I18nR.string.pdft_move_down))
                        }
                        TextButton(onClick = { selected = ArrayList(selected - uri) }) { Text(stringResource(I18nR.string.hc_remove)) }
                    }
                }
                HorizontalDivider()
            }
        } else {
            items(results, key = { it.uri.toString() }) { track ->
                val uri = track.uri.toString()
                val checked = uri in selected
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                        selected = ArrayList(if (it) selected + uri else selected - uri)
                    }.padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked, onCheckedChange = null)
                    Column {
                        Text(track.title)
                        Text(track.artist, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

private fun List<String>.move(from: Int, to: Int) = ArrayList(this).apply { add(to, removeAt(from)) }

@Composable
private fun PlaylistRow(title: String, subtitle: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
    }
}
