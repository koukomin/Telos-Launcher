package de.mm20.launcher2.comms.scrobble

import android.os.Looper
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.lang.reflect.Proxy
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScrobbleTrackerTimingTest {
    private class FakePlayer {
        var playing = false
        var playingReads = 0
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
            when (method.name) {
                "isPlaying" -> { playingReads++; playing }
                "getCurrentMediaItem" -> null
                "getMediaMetadata" -> MediaMetadata.EMPTY
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    else -> null
                }
            }
        } as Player
    }

    private fun clock(tracker: Any): ScrobblePlaybackClock = tracker.javaClass
        .getDeclaredField("playbackClock").apply { isAccessible = true }.get(tracker) as ScrobblePlaybackClock

    @Test fun musicAndRadioCountPlaybackBetweenTheLastTickAndPause() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val musicPlayer = FakePlayer()
        val radioPlayer = FakePlayer()
        val music = ScrobbleTracker(app, musicPlayer.player)
        val radio = RadioScrobbleTracker(app, radioPlayer.player)
        try {
            music.attach()
            radio.attach()
            musicPlayer.playing = true
            radioPlayer.playing = true
            music.onIsPlayingChanged(true)
            radio.onIsPlayingChanged(true)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2_300))
            musicPlayer.playing = false
            radioPlayer.playing = false
            music.onIsPlayingChanged(false)
            radio.onIsPlayingChanged(false)
            assertEquals(2_300L, clock(music).playedMs)
            assertEquals(2_300L, clock(radio).playedMs)
        } finally {
            music.release()
            radio.release()
        }
    }

    @Test fun musicTrackTransitionsDoNotMultiplyScheduledTicks() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val fake = FakePlayer().apply { playing = true }
        val tracker = ScrobbleTracker(app, fake.player)
        try {
            tracker.attach()
            repeat(3) { tracker.onMediaItemTransition(null, 0) }
            fake.playingReads = 0
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_600))
            assertEquals(2, fake.playingReads)
        } finally {
            tracker.release()
        }
    }
}
