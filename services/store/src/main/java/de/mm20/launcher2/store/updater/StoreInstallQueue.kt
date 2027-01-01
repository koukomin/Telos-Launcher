package de.mm20.launcher2.store.updater

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

enum class StoreQueuePhase { Queued, Downloading, Installing }

data class StoreQueueEntry(
    val id: String,
    val packageName: String?,
    val label: String,
    val launcher: Boolean,
    val phase: StoreQueuePhase = StoreQueuePhase.Queued,
    val paused: Boolean = false,
    val awaitingResult: Boolean = false,
)

data class StoreQueueSnapshot(
    val entries: List<StoreQueueEntry> = emptyList(),
    val paused: Boolean = false,
    internal val revision: Long = 0,
)

/**
 * The singleton Store handler's process-local admission queue. Download partials are persisted
 * by Downloader, not here: after process death the user must request an installation again.
 * Never persist/replay install consent, and never cancel a package installer handoff.
 */
class StoreInstallQueue(
    private val parallel: () -> Boolean,
    private val pauseTransfer: (String) -> Unit,
    private val resumeTransfer: (String) -> Unit,
) {
    private val lock = Any()
    private val mutable = MutableStateFlow(StoreQueueSnapshot())
    val state: StateFlow<StoreQueueSnapshot> = mutable
    private val jobs = mutableMapOf<String, Job>()
    private val cancelled = mutableSetOf<String>()
    private val pendingMonitors = mutableMapOf<String, suspend () -> Unit>()
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun publish(entries: List<StoreQueueEntry>, paused: Boolean = mutable.value.paused) {
        mutable.value = StoreQueueSnapshot(entries, paused, mutable.value.revision + 1)
    }

    private fun entry(id: String) = mutable.value.entries.firstOrNull { it.id == id }

    private fun duplicate(id: String, packageName: String?) = mutable.value.entries.any {
        it.id != id && packageName != null && it.packageName == packageName
    }

    /** Returns null for a duplicate or explicitly cancelled task, without cancelling its caller. */
    suspend fun <T : Any> run(request: StoreQueueEntry, work: suspend () -> T): T? = coroutineScope {
        val task = async(start = CoroutineStart.LAZY) {
            awaitAdmission(request.id)
            work()
        }
        val added = synchronized(lock) {
            if (entry(request.id) != null || duplicate(request.id, request.packageName)) false
            else {
                jobs[request.id] = task
                publish(mutable.value.entries + request)
                true
            }
        }
        if (!added) {
            task.cancel()
            return@coroutineScope null
        }
        try {
            task.await()
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        } finally {
            // Caller cancellation must not release a package while its handoff is still pending.
            withContext(NonCancellable) { task.join() }
            val monitor = synchronized(lock) {
                jobs.remove(request.id)
                cancelled.remove(request.id)
                resumeTransfer(request.id)
                pendingMonitors.remove(request.id).also { deferred ->
                    if (deferred == null) publish(mutable.value.entries.filterNot { it.id == request.id })
                }
            }
            if (monitor != null) monitorScope.launch {
                // A monitor returns only on a real terminal event or verified session
                // disappearance. Unexpected exceptions retain the visible reservation.
                try {
                    monitor()
                    synchronized(lock) { publish(mutable.value.entries.filterNot { it.id == request.id }) }
                } catch (_: Exception) { /* unknown outcome; reservation remains */ }
            }
        }
    }

    private suspend fun awaitAdmission(id: String) {
        while (true) {
            currentCoroutineContext().ensureActive()
            val seen = synchronized(lock) {
                val snapshot = mutable.value
                val candidate = entry(id) ?: throw CancellationException("Queue entry removed")
                if (id in cancelled) throw CancellationException("Queue entry cancelled")
                val active = snapshot.entries.filter { it.phase != StoreQueuePhase.Queued }
                val next = snapshot.entries.firstOrNull {
                    it.phase == StoreQueuePhase.Queued && it.id !in cancelled && !it.paused && !it.launcher
                } ?: snapshot.entries.firstOrNull { it.phase == StoreQueuePhase.Queued && it.id !in cancelled && !it.paused }
                val allowed = !snapshot.paused && !candidate.paused && next?.id == id &&
                    active.none { it.launcher } && active.size < (if (parallel()) 3 else 1) &&
                    (!candidate.launcher || (active.isEmpty() && snapshot.entries.none { !it.launcher }))
                if (allowed) {
                    publish(snapshot.entries.map {
                        if (it.id == id) it.copy(phase = StoreQueuePhase.Downloading) else it
                    })
                    return
                }
                snapshot.revision
            }
            state.first { it.revision != seen }
        }
    }

    /** Reserve the verified APK package before handing it to the installer, even for an unknown-source item. */
    suspend fun beginInstall(id: String, packageName: String): Boolean {
        val context = currentCoroutineContext()
        while (true) {
            currentCoroutineContext().ensureActive()
            val seen = synchronized(lock) {
                val snapshot = mutable.value
                val candidate = entry(id) ?: throw CancellationException("Queue entry removed")
                if (id in cancelled) throw CancellationException("Queue entry cancelled")
                if (duplicate(id, packageName)) return false
                if (!snapshot.paused && !candidate.paused) {
                    context.ensureActive()
                    if (jobs[id]?.isActive != true) throw CancellationException("Queue entry cancelled")
                    publish(snapshot.entries.map {
                        if (it.id == id) it.copy(packageName = packageName, phase = StoreQueuePhase.Installing) else it
                    })
                    return true
                }
                snapshot.revision
            }
            state.first { it.revision != seen }
        }
    }

    /** Transfer a handed-off reservation out of the caller's lifetime; never cancel it. */
    fun retainPending(id: String, monitor: suspend () -> Unit) = synchronized(lock) {
        check(entry(id)?.phase == StoreQueuePhase.Installing) { "Install was not handed off" }
        pendingMonitors[id] = monitor
        publish(mutable.value.entries.map { if (it.id == id) it.copy(awaitingResult = true) else it })
    }

    fun pauseAll() = synchronized(lock) {
        val snapshot = mutable.value
        snapshot.entries.filter { it.phase == StoreQueuePhase.Downloading }.forEach { pauseTransfer(it.id) }
        publish(snapshot.entries.map { if (it.phase != StoreQueuePhase.Installing) it.copy(paused = true) else it }, true)
    }

    fun resumeAll() = synchronized(lock) {
        val snapshot = mutable.value
        snapshot.entries.forEach { resumeTransfer(it.id) }
        publish(snapshot.entries.map { it.copy(paused = false) }, false)
    }

    fun pause(id: String) = synchronized(lock) {
        val current = entry(id) ?: return@synchronized
        if (current.phase == StoreQueuePhase.Installing) return@synchronized
        if (current.phase == StoreQueuePhase.Downloading) pauseTransfer(id)
        publish(mutable.value.entries.map { if (it.id == id) it.copy(paused = true) else it })
    }

    /** False means there is no live task; caller must request a new, authorized install. */
    fun resume(id: String): Boolean = synchronized(lock) {
        val current = entry(id) ?: return@synchronized false
        if (current.phase != StoreQueuePhase.Installing && !mutable.value.paused) {
            resumeTransfer(id)
            publish(mutable.value.entries.map { if (it.id == id) it.copy(paused = false) else it })
        }
        true
    }

    fun cancel(id: String) = synchronized(lock) {
        if (entry(id)?.phase != StoreQueuePhase.Installing) {
            jobs[id]?.let { job ->
                cancelled.add(id)
                job.cancel()
            }
        }
        Unit
    }

    fun cancelAll() = synchronized(lock) {
        val snapshot = mutable.value
        val cancellable = snapshot.entries.filter { it.phase != StoreQueuePhase.Installing }
        cancelled.addAll(cancellable.map { it.id })
        cancellable.forEach { jobs[it.id]?.cancel() }
        publish(mutable.value.entries, false)
    }
}
