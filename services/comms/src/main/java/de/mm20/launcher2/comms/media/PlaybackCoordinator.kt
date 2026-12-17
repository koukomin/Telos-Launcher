package de.mm20.launcher2.comms.media

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import de.mm20.launcher2.comms.media.video.VideoPrefs

/** Pauses audio for Video and TV, and optionally resumes audio they interrupted. Main thread only. */
@UnstableApi
object PlaybackCoordinator {
    const val KIND_MUSIC = "music"
    const val KIND_RADIO = "radio"

    class Participant(
        val isPlaying: () -> Boolean,
        val pause: () -> Unit,
        val resume: () -> Unit,
    )

    private val participants = HashMap<String, Participant>()
    private val handoff = PlaybackHandoff()

    fun register(kind: String, participant: Participant) {
        handoff.cancelAudio(kind)
        participants[kind] = participant
    }

    fun unregister(kind: String) {
        participants.remove(kind)
        handoff.cancelAudio(kind)
    }

    fun isWaiting(kind: String): Boolean = handoff.waiting(SystemClock.elapsedRealtime()) == kind

    fun onAudioCommand(kind: String) = handoff.cancelAudio(kind)

    fun onAudioPlayWhenReadyChanged(kind: String, playWhenReady: Boolean, reason: Int) {
        when {
            playWhenReady -> handoff.audioTookOver()
            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> handoff.focusLost(kind)
            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> onAudioCommand(kind)
        }
    }

    // A pause command still counts when the session is already paused by video and ExoPlayer
    // would not emit a playWhenReady change. Coordinator-initiated pauses use the raw player.
    open class AudioSessionPlayer(player: Player, private val kind: String) : ForwardingPlayer(player) {
        override fun pause() {
            onAudioCommand(kind)
            super.pause()
        }

        override fun stop() {
            onAudioCommand(kind)
            super.stop()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (!playWhenReady) onAudioCommand(kind)
            super.setPlayWhenReady(playWhenReady)
        }
    }

    fun onVideoRequested(id: Long) = handoff.request(id, activeAudio())

    fun onVideoStarted(id: Long) {
        for (kind in handoff.confirm(id, activeAudio(), SystemClock.elapsedRealtime())) {
            val participant = participants[kind] ?: continue
            runCatching { participant.pause() }.onFailure { handoff.cancelAudio(kind) }
        }
    }

    fun onVideoSuperseded(id: Long) = handoff.abandon(id)

    fun onVideoStopped(context: Context, id: Long) {
        val kind = handoff.finish(id, SystemClock.elapsedRealtime()) ?: return
        if (VideoPrefs.resumeAfterVideo(context)) {
            participants[kind]?.let { runCatching { if (!it.isPlaying()) it.resume() } }
        }
    }

    private fun activeAudio(): Set<String> =
        participants.filterValues { it.isPlaying() }.keys
}
