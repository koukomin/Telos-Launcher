package de.mm20.launcher2.ui.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.Image
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** CameraX must release the device before this one-shot RAW+JPEG session, then rebind afterwards. */
internal object CameraRawCapture {
    data class Exposure(val sensitivity: Int, val durationNs: Long, val focusDiopters: Float?, val whiteBalance: Int, val hdr: Boolean = false)

    fun supportsPair(map: android.hardware.camera2.params.StreamConfigurationMap?): Boolean =
        runCatching {
            map != null && !map.getOutputSizes(ImageFormat.RAW_SENSOR).isNullOrEmpty() &&
                !map.getOutputSizes(ImageFormat.JPEG).isNullOrEmpty()
        }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    suspend fun capture(context: Context, cameraId: String, rotation: Int, exposure: Exposure? = null): List<Uri> = withTimeout(20_000L + (exposure?.durationNs ?: 0L) / 1_000_000L) {
        suspendCancellableCoroutine { continuation ->
            val thread = HandlerThread("telos-raw").apply { start() }
            val handler = Handler(thread.looper)
            var device: CameraDevice? = null
            var session: CameraCaptureSession? = null
            var rawReader: ImageReader? = null
            var jpegReader: ImageReader? = null
            var raw: Image? = null
            var jpeg: Image? = null
            var result: TotalCaptureResult? = null
            var complete = false
            val pending = mutableMapOf<Long, Image>()
            val results = mutableMapOf<Long, TotalCaptureResult>()
            var processed = 0
            var baseExposure = 0.0
            fun close() {
                runCatching { session?.close() }; runCatching { device?.close() }
                pending.values.forEach { it.close() }; pending.clear()
                runCatching { raw?.close() }; runCatching { jpeg?.close() }
                runCatching { rawReader?.close() }; runCatching { jpegReader?.close() }
                thread.quitSafely()
            }
            fun fail(error: Throwable) {
                if (complete) return
                complete = true
                close()
                if (continuation.isActive) continuation.resumeWithException(error)
            }
            continuation.invokeOnCancellation { handler.post { complete = true; close() } }
            try {
                val manager = context.getSystemService(CameraManager::class.java)
                val characteristics = manager.getCameraCharacteristics(cameraId)
                check(characteristics[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES]
                    ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true) { "RAW unavailable" }
                val sizes = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: error("No camera outputs")
                check(supportsPair(sizes)) { "RAW/JPEG unavailable" }
                val rawSize = sizes.getOutputSizes(ImageFormat.RAW_SENSOR)?.minByOrNull { it.width.toLong() * it.height } ?: error("No RAW output")
                val jpegSizes = sizes.getOutputSizes(ImageFormat.JPEG) ?: error("No JPEG output")
                val jpegSize = jpegSizes.filter { it.width.toLong() * it.height <= 12_000_000 }.maxByOrNull { it.width.toLong() * it.height }
                    ?: jpegSizes.minBy { it.width.toLong() * it.height }
                val bracket = exposure?.takeIf { it.hdr }?.let {
                    val range = requireNotNull(characteristics[CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE])
                    requireNotNull(rawBracket(it.durationNs, range.lower, range.upper))
                }
                val fusion = bracket?.let {
                    require(rawSize.width.toLong() * rawSize.height <= 12_600_000L)
                    val pattern = requireNotNull(characteristics[CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN])
                    RawFusion(rawSize.width, rawSize.height, IntArray(4) { pattern.getOffsetForIndex(it % 2, it / 2) },
                        requireNotNull(characteristics[CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL]))
                }
                val rawOutput = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, bracket?.size ?: 1)
                rawReader = rawOutput
                val jpegOutput = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 1)
                jpegReader = jpegOutput
                fun finishIfReady() {
                    if (fusion == null && raw == null) return
                    if (fusion != null && processed != bracket?.size) return
                    val j = jpeg ?: return
                    val metadata = result ?: return
                    if (complete || !continuation.isActive) return
                    complete = true
                    val saved = mutableListOf<Uri>()
                    try {
                        val stem = "TELOS_${System.currentTimeMillis()}"
                        saved += save(context, "$stem.dng", "image/x-adobe-dng", publish = false) { output ->
                            DngCreator(characteristics, metadata).use { creator ->
                                creator.setOrientation(when (rotation) { 90 -> 6; 180 -> 3; 270 -> 8; else -> 1 })
                                if (fusion == null) creator.writeImage(output, requireNotNull(raw))
                                else creator.writeByteBuffer(output, rawSize, fusion.data, 0L)
                            }
                        }
                        saved += save(context, "$stem.jpg", "image/jpeg", publish = false) { output ->
                            writeCameraJpeg(j.planes[0].buffer, output)
                        }
                        if (Build.VERSION.SDK_INT >= 29) {
                            val updates = saved.mapTo(ArrayList()) { uri ->
                                android.content.ContentProviderOperation.newUpdate(uri)
                                    .withValue(MediaStore.Images.Media.IS_PENDING, 0)
                                    .withExpectedCount(1).build()
                            }
                            context.contentResolver.applyBatch(MediaStore.AUTHORITY, updates)
                        }
                        if (continuation.isActive) continuation.resume(saved)
                    } catch (error: Throwable) {
                        saved.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
                        if (continuation.isActive) continuation.resumeWithException(error)
                    } finally { close() }
                }
                fun consume(timestamp: Long) {
                    if (complete) return
                    val frame = pending[timestamp] ?: return
                    val meta = results[timestamp] ?: return
                    pending.remove(timestamp)
                    results.remove(timestamp)
                    if (fusion == null) {
                        raw = frame
                        result = meta
                    } else frame.use {
                        check(meta.request.tag == processed)
                        val ev = requireNotNull(meta[CaptureResult.SENSOR_EXPOSURE_TIME]).toDouble() *
                            requireNotNull(meta[CaptureResult.SENSOR_SENSITIVITY])
                        if (processed == 0) { result = meta; baseExposure = ev }
                        val plane = it.planes.single()
                        check(plane.pixelStride == 2)
                        fusion.add(plane.buffer, plane.rowStride, ev / baseExposure, processed == 0)
                        processed++
                    }
                    finishIfReady()
                }
                rawOutput.setOnImageAvailableListener({ reader ->
                    try {
                        val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                        if (complete) image.close() else { pending[image.timestamp] = image; consume(image.timestamp) }
                    } catch (error: Exception) { fail(error) }
                }, handler)
                jpegOutput.setOnImageAvailableListener({ reader ->
                    try {
                        val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                        if (complete) image.close() else { jpeg?.close(); jpeg = image; finishIfReady() }
                    } catch (error: Exception) { fail(error) }
                }, handler)
                manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (complete) { camera.close(); return }
                        device = camera
                        try { camera.createCaptureSession(listOf(rawOutput.surface, jpegOutput.surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(configured: CameraCaptureSession) {
                                if (complete) { configured.close(); return }
                                session = configured
                                try {
                                    val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                        addTarget(rawOutput.surface); addTarget(jpegOutput.surface)
                                        set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                                        exposure?.let {
                                            val sensitivity = requireNotNull(characteristics[CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE])
                                            val duration = requireNotNull(characteristics[CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE])
                                            set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                                            set(CaptureRequest.SENSOR_SENSITIVITY, sensitivity.clamp(it.sensitivity))
                                            set(CaptureRequest.SENSOR_EXPOSURE_TIME, duration.clamp(it.durationNs))
                                            if (it.whiteBalance in (characteristics[CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES] ?: intArrayOf())) {
                                                set(CaptureRequest.CONTROL_AWB_MODE, it.whiteBalance)
                                            }
                                            it.focusDiopters?.let { distance ->
                                                val maximum = characteristics[CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE] ?: 0f
                                                if (maximum > 0f && CaptureRequest.CONTROL_AF_MODE_OFF in
                                                    (characteristics[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES] ?: intArrayOf())) {
                                                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                                                    set(CaptureRequest.LENS_FOCUS_DISTANCE, distance.coerceIn(0f, maximum))
                                                }
                                            }
                                        }
                                        set(CaptureRequest.JPEG_ORIENTATION, rotation)
                                    }
                                    val callback = object : CameraCaptureSession.CaptureCallback() {
                                        override fun onCaptureCompleted(s: CameraCaptureSession, request: CaptureRequest, metadata: TotalCaptureResult) {
                                            if (complete) return
                                            try {
                                                val timestamp = requireNotNull(metadata[CaptureResult.SENSOR_TIMESTAMP])
                                                results[timestamp] = metadata
                                                consume(timestamp)
                                            } catch (error: Exception) { fail(error) }
                                        }
                                        override fun onCaptureFailed(s: CameraCaptureSession, request: CaptureRequest, failure: CaptureFailure) = fail(IOException("RAW capture failed"))
                                    }
                                    if (bracket == null) configured.capture(request.build(), callback, handler)
                                    else configured.captureBurst(bracket.mapIndexed { index, duration ->
                                        if (index == 1) request.addTarget(jpegOutput.surface)
                                        else if (index == 0 || index == 2) request.removeTarget(jpegOutput.surface)
                                        request.setTag(index)
                                        request.set(CaptureRequest.SENSOR_EXPOSURE_TIME, duration)
                                        request.build()
                                    }, callback, handler)
                                } catch (error: Exception) { fail(error) }
                            }
                            override fun onConfigureFailed(s: CameraCaptureSession) = fail(IOException("Unsupported RAW/JPEG combination"))
                        }, handler) } catch (error: Exception) { fail(error) }
                    }
                    override fun onDisconnected(camera: CameraDevice) { camera.close(); fail(IOException("Camera disconnected")) }
                    override fun onError(camera: CameraDevice, error: Int) { camera.close(); fail(IOException("Camera error $error")) }
                }, handler)
            } catch (error: Exception) { fail(error) }
        }
    }

    internal fun save(context: Context, name: String, mime: String, publish: Boolean = true, write: (java.io.OutputStream) -> Unit): Uri {
        if (Build.VERSION.SDK_INT < 29) {
            val file = File(context.getExternalFilesDir(Environment.DIRECTORY_DCIM), "TelosCamera/$name").apply { parentFile?.mkdirs() }
            try { file.outputStream().use(write) } catch (error: Exception) { file.delete(); throw error }
            android.media.MediaScannerConnection.scanFile(context, arrayOf(file.path), arrayOf(mime), null)
            return Uri.fromFile(file)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/TelosCamera"); put(MediaStore.Images.Media.IS_PENDING, 1)
        }) ?: throw IOException("Cannot create image")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("Cannot write image")).use(write)
            if (publish) check(resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) == 1)
            return uri
        } catch (error: Exception) { resolver.delete(uri, null, null); throw error }
    }
}
