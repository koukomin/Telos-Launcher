package de.mm20.launcher2.services.speech

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One generation owns the native recording resources. Admission and result publication are
 * atomic with stop/release; native creation and closing are never performed while another
 * recording job can still use them.
 */
internal class SpeechSessionGate {
    @Volatile
    private var generation = 0

    @Synchronized fun begin(): Int = ++generation
    @Synchronized fun invalidate() { generation++ }
    fun isCurrent(gen: Int): Boolean = gen == generation

    companion object {
        fun needsReload(cachedLang: String?, requestedLang: String): Boolean =
            cachedLang != requestedLang
    }
}

/**
 * Coordinates recording jobs and a language-keyed static Model cache. The admitted worker
 * alone may call [modelFor] or [discardCachedModel]. Tests use fake native resources; this
 * class does not depend on Android or Vosk.
 */
internal class SpeechSessionCoordinator<M : Any>(
    private val closeModel: (M) -> Unit,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private data class CachedModel<M>(val lang: String, val model: M)

    private val lock = Any()
    private val admission = Mutex()
    private val gate = SpeechSessionGate()
    private var activeJob: Job? = null
    private var cache: CachedModel<M>? = null
    private var releaseRequested = false

    /** Reserve synchronously before dispatching or waiting for the old recording. */
    fun begin(): Int {
        val (generation, previous) = synchronized(lock) { gate.begin() to activeJob }
        previous?.cancel()
        return generation
    }

    fun isCurrent(generation: Int): Boolean = gate.isCurrent(generation)

    /** The callback must not suspend. A result cannot be published after invalidation. */
    fun publishIfCurrent(generation: Int, publish: () -> Unit): Boolean = synchronized(lock) {
        if (!gate.isCurrent(generation)) false else {
            publish()
            true
        }
    }

    suspend fun launch(generation: Int, scope: CoroutineScope, record: suspend () -> Unit) {
        admission.withLock {
            currentCoroutineContext().ensureActive()
            if (!isCurrent(generation)) return@withLock
            val previous = synchronized(lock) { activeJob }
            previous?.join()
            if (previous != null) completed(previous)
            currentCoroutineContext().ensureActive()
            if (!isCurrent(generation)) return@withLock

            // A LAZY job cannot create native resources before its admission is visible to
            // stop/release. Even a canceled parent scope has a completion callback, so it
            // cannot leave a permanent claim on the cache.
            val job = scope.launch(dispatcher, start = CoroutineStart.LAZY) { record() }
            val admitted = synchronized(lock) {
                if (!gate.isCurrent(generation) || activeJob != null) false else {
                    activeJob = job
                    true
                }
            }
            if (!admitted) {
                job.cancel()
                return@withLock
            }
            job.invokeOnCompletion { completed(job) }
            job.start()
        }
    }

    fun stop(releaseModel: Boolean = false) {
        val (job, idleModel) = synchronized(lock) {
            gate.invalidate()
            if (releaseModel) releaseRequested = true
            activeJob to takeReleasedModelIfIdleLocked()
        }
        // The worker observes cancellation via nonblocking AudioRecord reads. It, not this
        // caller, stops/releases the recorder and closes its recognizer.
        job?.cancel()
        idleModel?.let(::closeSafely)
    }

    private fun completed(job: Job) {
        val idleModel = synchronized(lock) {
            if (activeJob === job) activeJob = null
            takeReleasedModelIfIdleLocked()
        }
        idleModel?.let(::closeSafely)
    }

    /** Caller holds the lock; detaching before close prevents another job reusing it. */
    private fun takeReleasedModelIfIdleLocked(): M? {
        if (!releaseRequested || activeJob != null) return null
        releaseRequested = false
        return cache?.model.also { cache = null }
    }

    fun modelFor(lang: String, load: () -> M): M {
        val (existing, obsolete) = synchronized(lock) {
            val current = cache
            if (current != null && !SpeechSessionGate.needsReload(current.lang, lang)) {
                current.model to null
            } else {
                cache = null
                null to current?.model
            }
        }
        if (existing != null) return existing
        obsolete?.let(::closeSafely)
        // The admitted worker still owns the cache while loading. release() can invalidate
        // and cancel it, but cannot close the model before its recognizer finishes.
        return load().also { loaded ->
            synchronized(lock) { cache = CachedModel(lang, loaded) }
        }
    }

    /** Private sessions never reuse or retain a cached normal-session model. */
    fun discardCachedModel() {
        val obsolete = synchronized(lock) { cache?.model.also { cache = null } }
        obsolete?.let(::closeSafely)
    }

    private fun closeSafely(model: M) {
        runCatching { closeModel(model) }
    }
}
