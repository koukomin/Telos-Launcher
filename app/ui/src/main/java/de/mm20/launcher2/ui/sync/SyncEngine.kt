package de.mm20.launcher2.ui.sync

import android.content.Context
import android.media.MediaScannerConnection
import de.mm20.launcher2.comms.files.TelosTrash
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class SyncEngine(private val context: Context, private val cli: AndroidCli) {
    private val setup get() = SyncStore.load(context)
    private fun save(next: Setup) = SyncStore.save(context, next)
    private fun index(item: HistoryItem) {
        save(setup.copy(items = setup.items.filterNot { it.stored == item.stored } + item, moving = null))
    }
    private val history = History(cli, { save(setup.copy(moving = it)) }, ::index)
    private fun forget(item: HistoryItem) = save(setup.copy(items = setup.items - item))
    private fun batch(job: SyncJob, root: String, time: Long = System.currentTimeMillis()) =
        job.batch(root, time, setup.global, TelosTrash(context).retentionDays)
    private fun scan(path: String) {
        if (path.startsWith('/')) MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
    }
    fun status(job: SyncJob, message: String, complete: Boolean = false, preview: Boolean = false) {
        save(setup.recordStatus(job, message, complete, preview, System.currentTimeMillis()))
    }
    private fun recover() {
        setup.moving?.let { item ->
            if (cli.stat(item.stored) != null) index(item) else save(setup.copy(moving = null))
        }
        for (batch in setup.pending) {
            history.index(batch)
            save(setup.copy(pending = setup.pending - batch))
        }
    }
    fun transfer(job: SyncJob, preview: Boolean, progress: (Progress) -> Unit) {
        job.validate()
        if (!preview) recover()
        val both = job.direction == Direction.BOTH
        val destination = if (preview || (job.mirror && !both)) cli.files(job.sides.first()).keys else emptySet()
        val existing = if (preview && both) destination.intersect(cli.files(job.remote).keys) else destination
        val parser = SyncLog(existing)
        val now = System.currentTimeMillis()
        val args = job.command(timestamp(now), preview, destination.size, cli.work)
        if (!preview) {
            job.protectFolders(cli)
            save(setup.copy(pending = job.sides.map { batch(job, it, now) }))
        }
        val result = cli.run(args) { parser.parse(it)?.let(progress) }
        if (!preview) recover()
        parser.check(result)
        if (!preview) job.sides.forEach(::scan)
        if (preview) SyncStore.preview.value = parser.report(job.id)
        status(job, if (preview) parser.preview.toString() else "✓ ${java.util.Date()}", !preview && both, preview)
    }
    fun manual(job: SyncJob, root: String, path: String) {
        recover()
        require(root == job.local || root == job.remote)
        job.protectFolders(cli)
        history.move(batch(job, root), path)
        scan("$root/$path")
    }
    fun restore(item: HistoryItem, copy: Boolean) {
        recover()
        require(item in setup.items)
        val job = setup.jobs.single { it.id == item.jobId }
        val root = listOf(job.local, job.remote).single { item.original.startsWith("$it/") }
        job.protectFolders(cli)
        scan(history.restore(batch(job, root), item, copy))
        if (!copy && !item.version) forget(item)
    }
    fun purge() {
        recover()
        for (job in setup.jobs) for (item in job.prune(setup.items, System.currentTimeMillis())) {
            val result = cli.call("deletefile", item.stored)
            if (result.code !in 3..4) result.checked()
            forget(item)
        }
    }
}

// A failed move in a managed folder must never fall through to permanent deletion.
internal suspend fun trashSyncFile(context: Context, path: String): Boolean = withContext(Dispatchers.IO) {
    if (!SyncStore.exists(context) || File(path).parentFile?.canonicalFile == File(context.filesDir, "CallRecordings").canonicalFile) {
        return@withContext false
    }
    SyncStore.lock.withLock {
        val (job, root) = SyncStore.load(context).ownerOf(path) ?: return@withLock false
        SyncEngine(context, AndroidCli(context).apply { detect() }).manual(job, root, path.removePrefix("$root/"))
        true
    }
}

/** Registers the sync trash handler for feature modules (see SyncTrash contract). */
fun registerSyncTrashHook() {
    de.mm20.launcher2.ui.common.SyncTrash.handler = { context, path -> trashSyncFile(context, path) }
}
