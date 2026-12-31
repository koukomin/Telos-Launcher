package de.mm20.launcher2.ui.network

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Poll immediately on each start and stop scheduling work while the owner is not started. */
internal suspend fun pollWhileStarted(lifecycle: Lifecycle, intervalMillis: Long, refresh: suspend () -> Unit) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
            refresh()
            delay(intervalMillis)
        }
    }
}
