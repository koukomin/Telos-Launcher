package de.mm20.launcher2.comms.media.video

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import de.mm20.launcher2.base.ProcessInfo
import de.mm20.launcher2.comms.media.PlaybackCoordinator
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import de.mm20.launcher2.base.containedScope
import de.mm20.launcher2.comms.media.video.trakt.Trakt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * What the player process hands back to the main process, which owns the stored data (watch
 * positions, Trakt login): the player sends a broadcast, [PlayerBridgeReceiver] does the work.
 */
object PlayerBridge {
    const val ACTION_STREMIO_PROGRESS = "de.mm20.launcher2.video.BRIDGE_STREMIO_PROGRESS"
    const val ACTION_RESUME = "de.mm20.launcher2.video.BRIDGE_RESUME"
    const val ACTION_VIDEO = "de.mm20.launcher2.video.BRIDGE_VIDEO"
    const val ACTION_SCROBBLE = "de.mm20.launcher2.video.BRIDGE_SCROBBLE"

    private const val HANDOFF_ACK_MS = 500L

    /** Capture the current audio before the isolated player asks Android for focus. Never block playback. */
    suspend fun requestVideoHandoff(context: Context, owner: Long) {
        if (!ProcessInfo.isolatedPlayer) {
            PlaybackCoordinator.onVideoRequested(owner)
            return
        }
        withTimeoutOrNull(HANDOFF_ACK_MS) {
            suspendCancellableCoroutine { continuation ->
                val intent = Intent(ACTION_VIDEO)
                    .setClassName(context.packageName, PlayerBridgeReceiver::class.java.name)
                    .putExtra("state", "requested")
                    .putExtra("owner", owner)
                    .putExtra("deadline", SystemClock.elapsedRealtime() + HANDOFF_ACK_MS)
                val ack = object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        continuation.resume(Unit)
                    }
                }
                runCatching { context.sendOrderedBroadcast(intent, null, ack, null, 0, null, null) }
                    .onFailure { continuation.resume(Unit) }
            }
        }
    }

    fun videoHandoffEvent(context: Context, owner: Long, state: String) {
        if (ProcessInfo.isolatedPlayer) {
            send(context, ACTION_VIDEO) { putLong("owner", owner); putString("state", state) }
        } else {
            dispatchVideoHandoff(context, owner, state)
        }
    }

    internal fun dispatchVideoHandoff(context: Context, owner: Long, state: String?) {
        if (owner <= 0L) return
        when (state) {
            "requested" -> PlaybackCoordinator.onVideoRequested(owner)
            "started" -> PlaybackCoordinator.onVideoStarted(owner)
            "stopped" -> PlaybackCoordinator.onVideoStopped(context, owner)
            "abandoned" -> PlaybackCoordinator.onVideoSuperseded(owner)
        }
    }

    fun send(context: Context, action: String, extras: Bundle.() -> Unit) {
        runCatching {
            val intent = Intent(action)
                .setClassName(context.packageName, PlayerBridgeReceiver::class.java.name)
                .putExtras(Bundle().apply(extras))
            context.sendBroadcast(intent)
        }
    }
}

class PlayerBridgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            PlayerBridge.ACTION_STREMIO_PROGRESS -> {
                val pending = goAsync()
                containedScope(Dispatchers.IO).launch {
                    var recorded: Pair<de.mm20.launcher2.comms.stremio.WatchProgress, String>? = null
                    try {
                        kotlinx.coroutines.withTimeout(8_000) {
                            de.mm20.launcher2.comms.stremio.StremioPlaybackBridge.decode(intent)?.let { pair ->
                                if (de.mm20.launcher2.comms.stremio.StremioPlaybackBridge.record(pair.first, pair.second)) recorded = pair
                            }
                        }
                    } catch (error: Exception) {
                        android.util.Log.w("StremioSync", "Could not persist playback: ${error.javaClass.simpleName}")
                    } finally { pending.finish() }
                    recorded?.let { (progress, session) ->
                        de.mm20.launcher2.comms.stremio.StremioPlaybackBridge.upload(progress, session, intent.getBooleanExtra("force", false))
                    }
                }
            }
            PlayerBridge.ACTION_RESUME -> {
                val uri = intent.getStringExtra("uri") ?: return
                ResumeStore.save(context, Uri.parse(uri), intent.getLongExtra("pos", 0L), intent.getLongExtra("dur", 0L))
            }
            PlayerBridge.ACTION_VIDEO -> {
                val state = intent.getStringExtra("state")
                if (state == "requested" && SystemClock.elapsedRealtime() >= intent.getLongExtra("deadline", 0L)) return
                PlayerBridge.dispatchVideoHandoff(context.applicationContext, intent.getLongExtra("owner", 0L), state)
            }
            PlayerBridge.ACTION_SCROBBLE -> {
                if (intent.hasExtra("id")) {
                    val app = context.applicationContext
                    val pending = goAsync()
                    containedScope(Dispatchers.IO).launch {
                        try {
                            de.mm20.launcher2.comms.media.video.trakt.TraktScrobbleWorker.enqueue(app, intent).result.get(5, java.util.concurrent.TimeUnit.SECONDS)
                        } catch (error: Exception) { android.util.Log.w("TraktSync", "Could not queue playback: ${error.javaClass.simpleName}") }
                        finally { pending.finish() }
                    }
                    return
                }
                val action = intent.getStringExtra("action") ?: return
                val name = intent.getStringExtra("name") ?: return
                val progress = intent.getFloatExtra("progress", 0f)
                val appContext = context.applicationContext
                val pending = goAsync()
                containedScope(Dispatchers.IO).launch {
                    try {
                        Trakt.scrobble(appContext, action, EpisodeParser.parse(name), progress)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
