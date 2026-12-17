package de.mm20.launcher2.ui.notes

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

enum class NotesFilter { Notes, Archive, Trash }

class NotesViewModel(app: Application) : AndroidViewModel(app), KoinComponent {
    val store: NotesStore by inject()
    val sync = NotesSync(app, store)

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(NotesFilter.Notes)
    val label = MutableStateFlow<String?>(null)
    val syncing = MutableStateFlow(false)
    val destinationResults = MutableStateFlow(sync.settings.destinationStatus)
    val lastSuccessfulSync = MutableStateFlow(sync.settings.lastSuccessfulSync)
    val syncHadIssues = MutableStateFlow(sync.settings.lastSyncHadIssues)
    val message = MutableStateFlow<String?>(null)

    init { viewModelScope.launch(Dispatchers.IO) { store.load() } }

    val labels: StateFlow<List<String>> = store.notes.combine(filter) { n, _ -> n.flatMap { it.labels }.distinct().sorted() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visible: StateFlow<List<Note>> = combine(store.notes, query, filter, label) { all, q, f, l ->
        all.filter {
            when (f) {
                NotesFilter.Notes -> !it.archived && !it.trashed
                NotesFilter.Archive -> it.archived && !it.trashed
                NotesFilter.Trash -> it.trashed
            }
        }.filter { l == null || l in it.labels }
            .filter { q.isBlank() || de.mm20.launcher2.comms.search.TelosSearch.matches(q, it.title, it.body, *it.labels.toTypedArray()) }
            .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.modifiedAt })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun save(n: Note) = viewModelScope.launch(Dispatchers.IO) { if (n.isEmpty) store.deleteForever(n.id) else store.saveEdited(n) }
    suspend fun setArchived(id: String, expectedArchived: Boolean, archived: Boolean): Boolean =
        withContext(Dispatchers.IO) { store.setArchived(id, expectedArchived, archived) }

    fun trash(n: Note) = viewModelScope.launch(Dispatchers.IO) { store.saveEdited(n.copy(trashed = true, pinned = false)) }
    fun restore(n: Note) = viewModelScope.launch(Dispatchers.IO) { store.saveEdited(n.copy(trashed = false)) }
    fun delete(n: Note) = viewModelScope.launch(Dispatchers.IO) { store.deleteForever(n.id) }
    fun emptyTrash() = viewModelScope.launch(Dispatchers.IO) { store.emptyTrash() }

    fun import(uris: List<Uri>) = viewModelScope.launch {
        val read = try { withContext(Dispatchers.IO) { NotesImport.read(getApplication(), uris) } } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            message.value = "error:${e.message.orEmpty()}"; return@launch
        }
        val (fresh, skipped) = withContext(Dispatchers.IO) {
            NotesSyncLogic.dedupe(read, store.notes.value).also { (f, _) -> f.forEach { store.save(it, touch = false) } }
        }
        message.value = "import:${fresh.size}:$skipped"
    }

    fun refreshDestinationResults() { destinationResults.value = sync.settings.destinationStatus }

    fun syncNow() = runSync(null)
    fun retrySync(target: NotesSyncTarget) = runSync(target)

    private fun runSync(target: NotesSyncTarget?) = viewModelScope.launch {
        if (syncing.value) return@launch
        syncing.value = true
        val r = try { if (target == null) sync.syncAll() else sync.retry(target) } finally { syncing.value = false }
        refreshDestinationResults()
        lastSuccessfulSync.value = sync.settings.lastSuccessfulSync
        syncHadIssues.value = sync.settings.lastSyncHadIssues
        message.value = when {
            !r.attempted -> "sync_not_configured"
            r.error != null -> "error:${r.error}"
            r.incomplete -> "sync_incomplete"
            else -> "sync:${r.uploaded}:${r.downloaded}:${r.skippedDeletes}"
        }
    }
}
