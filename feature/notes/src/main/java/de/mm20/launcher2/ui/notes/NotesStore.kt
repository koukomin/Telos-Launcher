package de.mm20.launcher2.ui.notes

import android.content.Context
import de.mm20.launcher2.backup.BackupGroup
import de.mm20.launcher2.backup.Backupable
import de.mm20.launcher2.backup.FullSnapshotComponent
import de.mm20.launcher2.backup.FullSnapshotGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.UUID

/** One note. [remoteId] is the document of the note in the synced folder, [ncId] its id in Nextcloud Notes. */
data class Note(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val body: String = "",
    val color: Int = 0,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val trashed: Boolean = false,
    val labels: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis(),
    val remoteId: String? = null,
    val ncId: String? = null,
) {
    val isEmpty: Boolean get() = title.isBlank() && body.isBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("title", title); put("body", body); put("color", color)
        put("pinned", pinned); put("archived", archived); put("trashed", trashed)
        put("labels", JSONArray(labels)); put("created", createdAt); put("modified", modifiedAt)
        remoteId?.let { put("remoteId", it) }
        ncId?.let { put("ncId", it) }
    }

    companion object {
        fun fromJson(o: JSONObject): Note {
            val labels = o.optJSONArray("labels")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            return Note(
                id = o.getString("id"),
                title = o.optString("title"),
                body = o.optString("body"),
                color = o.optInt("color"),
                pinned = o.optBoolean("pinned"),
                archived = o.optBoolean("archived"),
                trashed = o.optBoolean("trashed"),
                labels = labels,
                createdAt = o.optLong("created", System.currentTimeMillis()),
                modifiedAt = o.optLong("modified", System.currentTimeMillis()),
                remoteId = if (o.has("remoteId")) o.getString("remoteId") else null,
                ncId = if (o.has("ncId")) o.getString("ncId") else null,
            )
        }
    }
}

/**
 * The notes of Telos Notes, one JSON file per note in the app's private storage. This is the single
 * source of truth: the sync targets only copy to and from it.
 */
class NotesStore(private val context: Context) : Backupable {

    override val group: BackupGroup = BackupGroup.Notes

    private val previousDir get() = File(context.filesDir, "notes.snapshot-previous")
    private val dir: File
        get() {
            val live = File(context.filesDir, "notes")
            if (!live.exists() && previousDir.exists()) {
                Files.move(previousDir.toPath(), live.toPath(), ATOMIC_MOVE)
            }
            return live.also { it.mkdirs() }
        }
    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes
    private var loaded = false
    private val lock = Any()

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        _notes.value = dir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull {
            try { Note.fromJson(JSONObject(it.readText())) } catch (e: Exception) { null }
        }.sortedByDescending { it.modifiedAt }
    }

    fun load() = synchronized(lock) { loadLocked() }

    fun get(id: String): Note? = synchronized(lock) { loadLocked(); _notes.value.firstOrNull { it.id == id } }

    /** Saves a note as it is. Pass [touch] to set the modification time to now. */
    fun save(note: Note, touch: Boolean = true) = synchronized(lock) {
        require(isValidId(note.id)) { "Invalid note id" }
        loadLocked()
        val n = if (touch) note.copy(modifiedAt = System.currentTimeMillis()) else note
        writeAtomic(File(dir, "${n.id}.json"), n.toJson().toString())
        _notes.value = (_notes.value.filter { it.id != n.id } + n).sortedByDescending { it.modifiedAt }
    }

    /**
     * Saves a note that was edited on a copy that may be older than the stored note: the links to the
     * sync targets are taken from the stored note, a sync may have created them while the note was open.
     */
    fun saveEdited(note: Note, touch: Boolean = true) = synchronized(lock) {
        loadLocked()
        val cur = _notes.value.firstOrNull { it.id == note.id }
        save(note.copy(remoteId = cur?.remoteId ?: note.remoteId, ncId = cur?.ncId ?: note.ncId), touch)
    }

    /** Changes the stored note with [f], but only if it still has the modification time [expected] (it was not edited meanwhile). */
    fun update(id: String, expected: Long? = null, f: (Note) -> Note) = synchronized(lock) {
        loadLocked()
        val cur = _notes.value.firstOrNull { it.id == id } ?: return@synchronized
        if (expected != null && cur.modifiedAt != expected) return@synchronized
        save(f(cur), touch = false)
    }

    fun setArchived(id: String, expectedArchived: Boolean, archived: Boolean): Boolean = synchronized(lock) {
        loadLocked()
        val current = _notes.value.firstOrNull { it.id == id } ?: return@synchronized false
        val updated = archiveChange(current, expectedArchived, archived) ?: return@synchronized false
        save(updated)
        true
    }

    private val tombFile get() = File(context.filesDir, "notes_deleted.json")

    private fun tombs(kind: String): MutableSet<String> = try {
        JSONObject(tombFile.readText()).optJSONArray(kind)?.let { a -> (0 until a.length()).map { a.getString(it) }.toMutableSet() } ?: mutableSetOf()
    } catch (e: Exception) { mutableSetOf() }

    private fun writeTombs(kind: String, v: Set<String>) {
        val o = try { JSONObject(tombFile.readText()) } catch (e: Exception) { JSONObject() }
        o.put(kind, JSONArray(v.toList())); writeAtomic(tombFile, o.toString())
    }

    /** Ids in Nextcloud Notes of notes that were deleted for good here and still have to be deleted on the server. */
    fun pendingNcDeletes(): Set<String> = synchronized(lock) { tombs("nc") }
    /** Documents of the synced folder of notes that were deleted for good here and still have to be deleted there. */
    fun pendingRemoteDeletes(): Set<String> = synchronized(lock) { tombs("remote") }
    fun clearNcDelete(id: String) = synchronized(lock) { writeTombs("nc", tombs("nc") - id) }
    fun clearRemoteDelete(id: String) = synchronized(lock) { writeTombs("remote", tombs("remote") - id) }

    /** Deletes the note here. Its copies in the sync targets are deleted by the next sync, otherwise the sync would bring it back. */
    fun deleteForever(id: String) = synchronized(lock) {
        if (!isValidId(id)) return@synchronized
        loadLocked()
        _notes.value.firstOrNull { it.id == id }?.let { n ->
            n.ncId?.let { writeTombs("nc", tombs("nc") + it) }
            n.remoteId?.let { writeTombs("remote", tombs("remote") + it) }
        }
        File(dir, "$id.json").delete()
        _notes.value = _notes.value.filter { it.id != id }
    }

    fun emptyTrash() = synchronized(lock) {
        loadLocked()
        _notes.value.filter { it.trashed }.forEach { deleteForever(it.id) }
    }

    override suspend fun backup(toDir: File) = withContext(Dispatchers.IO) {
        val out = File(toDir, "notes").also { it.mkdirs() }
        // Copy under the same lock saves use, so a note cannot change mid-copy.
        synchronized(lock) {
            loadLocked()
            dir.listFiles().orEmpty().forEach { it.copyTo(File(out, it.name), overwrite = true) }
        }
    }

    /** Restores the notes. A note that exists on both sides stays as the newer one. */
    override suspend fun restore(fromDir: File) = withContext(Dispatchers.IO) {
        load()
        val src = File(fromDir, "notes")
        src.listFiles { f -> f.extension == "json" }.orEmpty().forEach { f ->
            val n = try { Note.fromJson(JSONObject(f.readText())) } catch (e: Exception) { return@forEach }
            // the id becomes a file name
            if (!Regex("[A-Za-z0-9_-]+").matches(n.id)) return@forEach
            val existing = get(n.id)
            // links to the sync targets of the other phone mean nothing here: the sync would treat the note as deleted there
            if (existing == null) save(n.copy(remoteId = null, ncId = null), touch = false)
            else if (existing.modifiedAt < n.modifiedAt) save(n.copy(remoteId = existing.remoteId, ncId = existing.ncId), touch = false)
        }
    }

    val fullSnapshot: FullSnapshotComponent = object : FullSnapshotComponent {
        override val id = "notes"
        override val group = FullSnapshotGroup.Notes

        override suspend fun backup(toDir: File) = synchronized(lock) {
            loadLocked()
            val records = _notes.value.map { it.copy(remoteId = null, ncId = null).toJson() }
            File(toDir, "notes.json").writeText(JSONArray(records).toString())
        }

        override suspend fun validate(fromDir: File) {
            readSnapshot(fromDir)
        }

        override suspend fun restore(fromDir: File) {
            val incoming = readSnapshot(fromDir)
            synchronized(lock) {
                loadLocked()
                val current = _notes.value.associateBy { it.id }
                val nextNotes = incoming.map { note ->
                    val old = current[note.id]
                    note.copy(remoteId = old?.remoteId, ncId = old?.ncId)
                }
                val live = dir
                val previous = previousDir
                check(!previous.exists() || previous.deleteRecursively())
                val staged = Files.createTempDirectory(context.filesDir.toPath(), "notes.snapshot-tmp-").toFile()
                try {
                    for (note in nextNotes) {
                        writeAtomic(File(staged, "${note.id}.json"), note.toJson().toString())
                    }
                    Files.move(live.toPath(), previous.toPath(), ATOMIC_MOVE)
                    try {
                        Files.move(staged.toPath(), live.toPath(), ATOMIC_MOVE)
                    } catch (failure: Exception) {
                        Files.move(previous.toPath(), live.toPath(), ATOMIC_MOVE)
                        throw failure
                    }
                    _notes.value = nextNotes.sortedByDescending { it.modifiedAt }
                    previous.deleteRecursively()
                } finally {
                    staged.deleteRecursively()
                }
            }
        }

        private fun readSnapshot(fromDir: File): List<Note> {
            val file = File(fromDir, "notes.json")
            require(file.isFile && file.length() in 2..32L * 1024 * 1024)
            val records = JSONArray(file.readText())
            val notes = (0 until records.length()).map { Note.fromJson(records.getJSONObject(it)) }
            require(notes.all { it.id.matches(Regex("[A-Za-z0-9_-]{1,128}")) })
            require(notes.distinctBy { it.id }.size == notes.size)
            return notes
        }
    }

    companion object {
        /** The id becomes a file name, so it must never contain a path separator or dot segment. */
        internal fun isValidId(id: String): Boolean = id.matches(Regex("[A-Za-z0-9_-]{1,128}"))

        /** A crash or a full disk while writing must not leave a truncated (= unreadable = lost) note behind. */
        internal fun writeAtomic(target: File, text: String) {
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) { tmp.delete(); throw java.io.IOException("Could not write ${target.name}") }
            }
        }

        val Colors = listOf(0x00000000, 0xFFF28B82.toInt(), 0xFFFBBC04.toInt(), 0xFFFFF475.toInt(), 0xFFCCFF90.toInt(),
            0xFFA7FFEB.toInt(), 0xFFCBF0F8.toInt(), 0xFFAECBFA.toInt(), 0xFFD7AEFB.toInt(), 0xFFFDCFE8.toInt())
    }
}
