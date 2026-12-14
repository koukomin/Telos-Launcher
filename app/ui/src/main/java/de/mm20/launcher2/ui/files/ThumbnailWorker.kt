package de.mm20.launcher2.ui.files

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Run a bounded thumbnail operation and release its worker on every exit path. */
internal fun <T> runThumbnailWorker(timeout: Long, unit: TimeUnit, action: () -> T): T {
    val executor = Executors.newSingleThreadExecutor()
    try {
        return executor.submit(Callable { action() }).get(timeout, unit)
    } finally {
        executor.shutdownNow()
    }
}
