package de.mm20.launcher2.comms.radio

import de.mm20.launcher2.comms.media.PlaybackSleepTimer
import kotlinx.coroutines.flow.StateFlow

/**
 * Sleep timer for the radio. The UI starts it, the player service registers [onExpire] and stops
 * playback when time is up. Lives in the app process like the service itself.
 */
object RadioSleepTimer {
    private val timer = PlaybackSleepTimer()

    /** Wall-clock time (ms) when playback will stop, or 0 when no timer is running */
    val endsAt: StateFlow<Long> = timer.endsAt

    var onExpire: (() -> Unit)?
        get() = timer.onExpire
        set(value) { timer.onExpire = value }

    fun start(minutes: Int) = timer.start(minutes)

    fun cancel() = timer.cancel()
}
