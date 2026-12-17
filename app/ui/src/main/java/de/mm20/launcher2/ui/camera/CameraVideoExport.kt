@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package de.mm20.launcher2.ui.camera

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.effect.FrameDropEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

/** Stages creative recordings privately and publishes only a finished export. Main-thread owned. */
internal class CameraVideoExport(
    context: Context,
    private val source: File,
    private val values: ContentValues,
    private val options: CameraVideoOptions,
    private val playbackSpeed: Float,
    private val onDone: (Uri) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val context = context.applicationContext
    private var transformer: Transformer? = null
    private var output: File? = null

    fun start() {
        try {
            val file = File(context.cacheDir, "telos-video-export-${UUID.randomUUID()}.mp4")
            output = file
            val effect = when (options.mode) {
                CameraVideoMode.Portrait -> cameraPortraitEffect(context)
                CameraVideoMode.Nightscape -> cameraNightscapeEffect
                CameraVideoMode.Timelapse, CameraVideoMode.Hyperlapse -> FrameDropEffect.createDefaultFrameDropEffect(30f)
                CameraVideoMode.Standard -> error("Standard video does not require export")
            }
            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(source)))
                .setEffects(Effects(emptyList(), listOf(effect)))
                .setRemoveAudio(options.mode.silent)
                .apply {
                    if (options.mode.silent) {
                        setSpeed(object : SpeedProvider {
                            override fun getSpeed(timeUs: Long) = playbackSpeed
                            override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
                        })
                    }
                }.build()
            val instance = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        transformer = null
                        output = null
                        publisher.execute {
                            source.delete()
                            val result = runCatching { publish(file) }
                            file.delete()
                            ContextCompat.getMainExecutor(context).execute {
                                result.fold(onDone, { onError(it.localizedMessage.orEmpty()) })
                            }
                        }
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        transformer = null
                        cleanUp()
                        onError(exportException.localizedMessage.orEmpty())
                    }
                }).build()
            transformer = instance
            instance.start(item, file.absolutePath)
        } catch (e: Exception) {
            cancel()
            onError(e.localizedMessage.orEmpty())
        }
    }

    fun cancel() {
        try {
            transformer?.cancel()
        } finally {
            transformer = null
            cleanUp()
        }
    }

    private fun cleanUp() {
        deleteStaging(source, output)
        output = null
    }

    private fun publish(file: File): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 29) values.put(MediaStore.Video.Media.IS_PENDING, 1)
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Could not create video in the media library")
        try {
            resolver.openOutputStream(uri)?.use { destination ->
                file.inputStream().use { it.copyTo(destination) }
            } ?: throw IOException("Could not open video output")
            if (Build.VERSION.SDK_INT >= 29) {
                val published = resolver.update(uri, ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }, null, null)
                if (published == 0) throw IOException("Could not publish video")
            }
            return uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    companion object {
        private val publisher = Executors.newSingleThreadExecutor()

        fun deleteStaging(vararg files: File?) {
            if (files.any { it != null }) publisher.execute { files.forEach { it?.delete() } }
        }
    }
}
