package de.mm20.launcher2.comms.scrobble

import android.os.Looper
import android.os.SystemClock
import android.content.Context
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.lang.reflect.Proxy
import java.time.Duration
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScrobbleTrackerTimingTest {
    private class FakePlayer {
        var playing = false
        var playingReads = 0
        var durationMs = 0L
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
            when (method.name) {
                "isPlaying" -> { playingReads++; playing }
                "getCurrentMediaItem" -> null
                "getMediaMetadata" -> MediaMetadata.EMPTY
                "getDuration" -> durationMs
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

    private fun field(tracker: Any, name: String) = tracker.javaClass.getDeclaredField(name).apply { isAccessible = true }

    private class RecordingExecutor : AbstractExecutorService() {
        val tasks = mutableListOf<Runnable>()
        private var stopped = false
        override fun execute(command: Runnable) { tasks += command }
        override fun shutdown() { stopped = true }
        override fun shutdownNow(): MutableList<Runnable> { stopped = true; return mutableListOf() }
        override fun isShutdown() = stopped
        override fun isTerminated() = stopped
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = stopped
    }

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

    @Test fun radioFinalizesAQualifiedAnnouncementAtMetadataOrStationChange() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        app.getSharedPreferences("scrobble", Context.MODE_PRIVATE).edit().clear().commit()
        for (stationChange in listOf(false, true)) {
            val fake = FakePlayer().apply { playing = true }
            val tracker = RadioScrobbleTracker(app, fake.player)
            try {
                tracker.attach()
                field(tracker, "key").set(tracker, "station|Artist|Song")
                field(tracker, "track").set(tracker, ScrobbleTrack("Artist", "Song", "", 0))
                field(tracker, "cachedConfig").set(tracker, ScrobbleConfig(lastfmEnabled = true, lastfmSession = "synthetic", radioEnabled = true))
                field(tracker, "cachedAt").setLong(tracker, SystemClock.elapsedRealtime())
                clock(tracker).reset(SystemClock.elapsedRealtime() - 60_000L, true)
                if (stationChange) tracker.onMediaItemTransition(null, 0)
                else tracker.onMediaMetadataChanged(MediaMetadata.EMPTY)
                assertEquals("station|Artist|Song", field(tracker, "lastScrobbledKey").get(tracker))
                assertFalse(field(tracker, "nowPlayingSent").getBoolean(tracker))
            } finally {
                tracker.release()
            }
        }
    }

    @Test fun musicTransitionDoesNotUseTheNewTracksDurationOrSendOldNowPlaying() {
        val app = RuntimeEnvironment.getApplication().applicationContext
        val fake = FakePlayer().apply { playing = true; durationMs = 120_000L }
        val tracker = ScrobbleTracker(app, fake.player)
        val executor = RecordingExecutor()
        try {
            (field(tracker, "network").get(tracker) as ExecutorService).shutdownNow()
            field(tracker, "network").set(tracker, executor)
            tracker.attach()
            field(tracker, "cachedConfig").set(tracker, ScrobbleConfig(lastfmEnabled = true, lastfmSession = "synthetic", musicEnabled = true))
            field(tracker, "cachedAt").setLong(tracker, SystemClock.elapsedRealtime())
            field(tracker, "track").set(tracker, ScrobbleTrack("Artist", "Old", "", 0))
            clock(tracker).reset(SystemClock.elapsedRealtime() - 60_000L, true)
            tracker.onMediaItemTransition(null, 0)
            assertEquals(0, executor.tasks.size)

            field(tracker, "track").set(tracker, ScrobbleTrack("Artist", "Old", "", 120))
            field(tracker, "nowPlayingSent").setBoolean(tracker, false)
            clock(tracker).reset(SystemClock.elapsedRealtime() - 60_000L, true)
            tracker.onMediaItemTransition(null, 0)
            assertEquals(1, executor.tasks.size)
        } finally {
            tracker.release()
        }
    }
}
