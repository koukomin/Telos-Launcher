package de.mm20.launcher2.ui.comms

import android.net.Uri
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import de.mm20.launcher2.ktx.PhoneNumberKey

internal data class MessageDraft(val body: String = "", val attachments: List<Uri> = emptyList())

/** Shared by all Phone and Messages hosts in this process, so their writes cannot overwrite each other. */
internal class MessageDraftSession {
    private val drafts = mutableStateMapOf<String, MessageDraft>()
    private val storageScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var archive: MessageDraftArchive? = null
    private var saveJob: Job? = null
    private var initialized = false
    private var attachmentRevision = 0L
    private val dirtyAttachments = mutableMapOf<String, Long>()
    var ready by mutableStateOf(false)
        private set
    var saveFailed by mutableStateOf(false)
        private set

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        storageScope.launch {
            val storage = MessageDraftArchive(context)
            try {
                val loaded = archiveLock.withLock { withContext(Dispatchers.IO) { storage.load() } }
                drafts.putAll(loaded.drafts)
                archive = storage
                saveFailed = !loaded.complete
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Never overwrite an unreadable archive.
                saveFailed = true
            }
            ready = true
        }
    }

    internal fun key(address: String): String = address.split(",")
        .map { part -> PhoneNumberKey.of(part).ifEmpty { part.trim().lowercase(java.util.Locale.ROOT) } }
        .sorted()
        .joinToString(",")

    fun get(address: String): MessageDraft = drafts[key(address)] ?: MessageDraft()

    fun setBody(address: String, body: String) {
        update(address, get(address).copy(body = body))
    }

    fun setAttachments(address: String, attachments: List<Uri>) {
        val previous = get(address).attachments.toSet()
        attachmentRevision++
        attachments.filterNot { it in previous }.forEach { dirtyAttachments[it.toString()] = attachmentRevision }
        update(address, get(address).copy(attachments = attachments))
    }

    fun appendShared(address: String, body: String, attachments: List<Uri>) {
        if (body.isNotEmpty() || attachments.isNotEmpty()) {
            if (attachments.isNotEmpty()) {
                attachmentRevision++
                attachments.forEach { dirtyAttachments[it.toString()] = attachmentRevision }
            }
            val existing = get(address)
            update(address, MessageDraft(
                body = listOf(existing.body, body).filter(String::isNotBlank).joinToString("\n"),
                attachments = existing.attachments + attachments,
            ))
        }
    }

    private fun update(address: String, value: MessageDraft) {
        if (value.body.isEmpty() && value.attachments.isEmpty()) drafts.remove(key(address))
        else drafts[key(address)] = value
        val storage = archive ?: return
        val snapshot = drafts.toMap()
        val revision = attachmentRevision
        val refreshUris = dirtyAttachments.filterValues { it <= revision }.keys.toSet()
        saveJob?.cancel()
        saveJob = storageScope.launch {
            delay(300)
            try {
                val saved = archiveLock.withLock {
                    withContext(Dispatchers.IO) { storage.save(snapshot, refreshUris) }
                }
                if (saved) dirtyAttachments.entries.removeAll { it.value <= revision }
                saveFailed = !saved
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                saveFailed = true
            }
        }
    }
    companion object {
        private val archiveLock = Mutex()
    }

}


/** INVARIANT: A recipient's draft must never be shown or cleared in another conversation. */
internal class MessageDraftsViewModel(
    private val session: MessageDraftSession = sharedSession,
) : ViewModel() {
    val ready: Boolean get() = session.ready
    val saveFailed: Boolean get() = session.saveFailed
    fun initialize(context: Context) = session.initialize(context)
    fun get(address: String): MessageDraft = session.get(address)
    fun setBody(address: String, body: String) = session.setBody(address, body)
    fun setAttachments(address: String, attachments: List<Uri>) = session.setAttachments(address, attachments)
    fun appendShared(address: String, body: String, attachments: List<Uri>) = session.appendShared(address, body, attachments)

    companion object {
        private val sharedSession = MessageDraftSession()
    }
}
