package de.mm20.launcher2.ui.media.video

import android.content.Context
import android.graphics.ImageFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.comms.media.MediaDecoderPack
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Test

@UnstableApi
class LocalMediaCompatibilityTest {
    private class CompatibilityGap(message: String) : Exception(message)
    @Test fun mp4DecodesAndSeeksWithGreekSubtitles() = runBlocking {
        checkLocal("h264-aac.mp4", video = true, subtitle = true)
    }

    @Test fun webmDecodesAndSeeks() = runBlocking {
        checkLocal("vp8-vorbis.webm", video = true)
    }

    @Test fun flacPlaysAndSeeks() = runBlocking {
        checkLocal("example.flac", video = false)
    }

    // These are device/engine probes, not promises of AVI or ASF support.
    @Test fun reportLegacyContainerCompatibility() = runBlocking {
        for (fixture in listOf("mpeg4-mp3.avi", "wmv2-wma.asf")) {
            val result = try {
                checkLocal(fixture, video = true)
                "decoded, played and sought"
            } catch (failure: PlaybackException) {
                failure.errorCodeName
            } catch (gap: CompatibilityGap) {
                gap.message.orEmpty()
            } catch (_: TimeoutCancellationException) {
                "timed out"
            }
            Log.i("TelosMediaCompat", "$fixture: $result")
        }
    }

    private suspend fun checkLocal(name: String, video: Boolean, subtitle: Boolean = false) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val directory = withContext(Dispatchers.IO) {
            File.createTempFile("media-compat-", "", context.cacheDir).apply {
                check(delete() && mkdir())
            }
        }
        try {
            val item = withContext(Dispatchers.IO) {
                fun copy(asset: String) = File(directory, asset).also { out ->
                    assets.open("media-compatibility/$asset").use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    }
                }
                MediaItem.Builder().setUri(Uri.fromFile(copy(name))).apply {
                    if (subtitle) {
                        setSubtitleConfigurations(listOf(
                            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(copy("greek.srt")))
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                .setLanguage("el")
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                .build()
                        ))
                    }
                }.build()
            }
            withContext(Dispatchers.Main) {
                val frames = if (video) ImageReader.newInstance(160, 96, ImageFormat.PRIVATE, 2) else null
                try {
                    frames?.setOnImageAvailableListener(
                        { reader -> reader.acquireLatestImage()?.close() },
                        Handler(Looper.getMainLooper()),
                    )
                    val player = ExoPlayer.Builder(context, MediaDecoderPack.renderersFactory(context)).build()
                    try {
                        val frame = CompletableDeferred<Unit>()
                        val greek = CompletableDeferred<Unit>()
                        player.addListener(object : Player.Listener {
                            override fun onRenderedFirstFrame() { frame.complete(Unit) }
                            override fun onCues(cueGroup: CueGroup) {
                                if (cueGroup.cues.any { it.text?.contains("Ελληνικά") == true }) greek.complete(Unit)
                            }
                        })
                        player.volume = 0f
                        frames?.let { player.setVideoSurface(it.surface) }
                        player.setMediaItem(item)
                        player.prepare()
                        await(player) { player.playbackState == Player.STATE_READY }
                        if (player.duration !in 2800..3300) throw CompatibilityGap("unexpected duration")
                        if (!player.isCurrentMediaItemSeekable) throw CompatibilityGap("not seekable")
                        player.seekTo(1200)
                        player.play()
                        await(player) {
                            player.isPlaying && player.currentPosition >= 1450 &&
                                (!video || frame.isCompleted) && (!subtitle || greek.isCompleted)
                        }
                    } finally {
                        player.release()
                    }
                } finally {
                    frames?.close()
                }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { directory.deleteRecursively() }
        }
    }

    private suspend fun await(player: Player, reached: () -> Boolean) = withTimeout(8_000) {
        while (true) {
            player.playerError?.let { throw it }
            if (reached()) break
            delay(25)
        }
    }
}
