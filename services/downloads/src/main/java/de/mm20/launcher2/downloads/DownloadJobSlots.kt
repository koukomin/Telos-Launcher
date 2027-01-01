package de.mm20.launcher2.downloads

import kotlinx.coroutines.Job

/**
 * A cancelled [Job] may still own its files during non-cancellable cleanup.
 * Its slot remains reserved until the completion callback releases the exact job.
 * A removal holds an additional reservation until cleanup and deletion finish.
 */
internal class DownloadJobSlots {
    private val jobs = mutableMapOf<String, Job>()
    private val removing = mutableSetOf<String>()

    @Synchronized
    operator fun get(id: String): Job? = jobs[id]

    @Synchronized
    fun reserve(id: String, job: Job): Boolean {
        if (id in jobs || id in removing) return false
        jobs[id] = job
        return true
    }

    @Synchronized
    fun release(id: String, job: Job): Boolean {
        if (jobs[id] !== job) return false
        jobs.remove(id)
        return true
    }

    @Synchronized
    fun hasJobs(): Boolean = jobs.isNotEmpty()

    @Synchronized
    fun beginRemoval(id: String): Boolean = removing.add(id)

    @Synchronized
    fun isRemoving(id: String): Boolean = id in removing

    @Synchronized
    fun finishRemoval(id: String) { removing.remove(id) }
}
