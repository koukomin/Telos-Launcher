package de.mm20.launcher2.comms.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import de.mm20.launcher2.comms.media.video.VideoPrefs

/**
 * Pause video when the screen turns off; resume after unlock.
 * INVARIANT: only resume if this gate paused playback, and only on ACTION_USER_PRESENT.
 */
object ScreenOffPlayback {
    fun shouldPause(prefOn: Boolean, playWhenReady: Boolean): Boolean = prefOn && playWhenReady

    fun shouldResume(prefOn: Boolean, pausedByGate: Boolean): Boolean = prefOn && pausedByGate

    fun install(
        context: Context,
        player: () -> Player?,
        prefKey: () -> String,
    ): BroadcastReceiver {
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            @Volatile private var pausedByGate = false
            override fun onReceive(c: Context?, intent: Intent?) {
                val p = player() ?: return
                val key = prefKey()
                val on = VideoPrefs.pauseOnScreenOff(app, key)
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        if (!shouldPause(on, p.playWhenReady)) return
                        pausedByGate = true
                        runCatching { p.pause() }
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        if (!shouldResume(on, pausedByGate)) {
                            pausedByGate = false
                            return
                        }
                        pausedByGate = false
                        runCatching { p.play() }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        return receiver
    }

    fun uninstall(context: Context, receiver: BroadcastReceiver?) {
        if (receiver == null) return
        runCatching { context.applicationContext.unregisterReceiver(receiver) }
    }
}
