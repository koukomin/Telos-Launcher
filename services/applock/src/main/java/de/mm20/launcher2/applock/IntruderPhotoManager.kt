package de.mm20.launcher2.applock

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.media.ImageReader
import android.util.Log
import androidx.core.content.getSystemService
import de.mm20.launcher2.preferences.applock.AppLockSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Silent front-camera capture triggered by a failed App Lock authentication attempt. Storage
 * ([IntruderPhotoStorage]) defaults to app-private internal storage, never uploaded, shared, or
 * exposed via MediaStore or any content provider - a custom folder is opt-in.
 */
class IntruderPhotoManager(
    private val context: Context,
    private val appLockSettings: AppLockSettings,
) {
    private val storage = IntruderPhotoStorage(context, appLockSettings)

    // A single persistent background thread for the camera2 callbacks, kept alive for this
    // singleton's process lifetime rather than spun up/torn down per capture - CameraDevice.close()
    // delivers its onClosed callback asynchronously, so quitting the thread right after a capture
    // races that callback and logs a "dead thread" warning even though nothing is broken.
    private val cameraThread by lazy { HandlerThread("IntruderPhotoCamera").apply { start() } }
    private val cameraHandler by lazy { Handler(cameraThread.looper) }

    /**
     * Silently captures one front-camera photo and stores it locally. Never throws and never
     * surfaces an error to the caller - missing hardware, missing permission, or any capture
     * failure is swallowed, since this must not be able to disrupt the lock gate it's called
     * from.
     */
    suspend fun capture() {
        try {
            val bytes = captureJpeg() ?: return
            storage.write(bytes)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to capture intruder photo", e)
        }
    }

    suspend fun listPhotos(): List<IntruderPhoto> = storage.list()

    suspend fun delete(photo: IntruderPhoto) = storage.delete(photo)

    suspend fun deleteAll() {
        storage.list().forEach { storage.delete(it) }
    }

    suspend fun deleteAllIfUnchanged(expected: List<IntruderPhoto>): Boolean =
        storage.deleteAllIfUnchanged(expected)

    /** Deletes any photo older than the configured retention period. */
    suspend fun deleteExpired() {
        // a restored or hand edited value of 0 or less must not mean "delete everything now"
        val retentionDays = appLockSettings.intruderPhotoRetentionDays.first()
            .coerceIn(1, de.mm20.launcher2.preferences.applock.INTRUDER_PHOTO_MAX_RETENTION_DAYS)
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays.toLong())
        storage.list().forEach { if (it.lastModified < cutoff) storage.delete(it) }
    }

    /** Human-readable current storage location, for display in settings. */
    suspend fun currentStorageDisplayPath(): String = storage.displayPath()

    /** Switches to a custom SAF folder, or back to the default internal storage if [treeUri] is
     * null. See [IntruderPhotoStorage.setCustomFolder]. */
    suspend fun setCustomFolder(treeUri: Uri?) = storage.setCustomFolder(treeUri)

    suspend fun setVisibleInGallery(visible: Boolean) {
        appLockSettings.setIntruderPhotoVisibleInGallery(visible)
        storage.applyVisibility(visible)
    }

    private suspend fun captureJpeg(): ByteArray? {
        val cameraManager = context.getSystemService<CameraManager>() ?: return null
        val cameraId = cameraManager.cameraIdList.firstOrNull {
            cameraManager.getCameraCharacteristics(it)
                .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        } ?: return null

        val configs = cameraManager.getCameraCharacteristics(cameraId)
            .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val size = configs?.getOutputSizes(ImageFormat.JPEG)?.minByOrNull { it.width * it.height }
            ?: return null

        val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 1)
        try {
            return withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
                openCameraAndCapture(cameraManager, cameraId, reader, cameraHandler)
            }
        } finally {
            reader.close()
        }
    }

    private suspend fun openCameraAndCapture(
        cameraManager: CameraManager,
        cameraId: String,
        reader: ImageReader,
        handler: Handler,
    ): ByteArray? = suspendCancellableCoroutine { cont ->
        val resources = CaptureResources<CameraDevice, CameraCaptureSession>(
            closeDevice = { it.close() },
            closeSession = { it.close() },
        )

        fun finish(result: ByteArray?) {
            if (resources.finish() && cont.isActive) cont.resumeWith(Result.success(result))
        }

        reader.setOnImageAvailableListener({ r ->
            val image = try {
                r.acquireLatestImage()
            } catch (_: Exception) {
                null
            }
            if (image != null) {
                val bytes = try {
                    image.use {
                        val buffer = it.planes[0].buffer
                        ByteArray(buffer.remaining()).also { bytes -> buffer.get(bytes) }
                    }
                } catch (_: Exception) { null }
                finish(bytes)
            }
        }, handler)

        try {
            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(cameraDevice: CameraDevice) {
                    if (!resources.attachDevice(cameraDevice)) return
                    try {
                        cameraDevice.createCaptureSession(
                            listOf(reader.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(s: CameraCaptureSession) {
                                    if (!resources.attachSession(s)) return
                                    try {
                                        val request = cameraDevice.createCaptureRequest(
                                            CameraDevice.TEMPLATE_STILL_CAPTURE
                                        ).apply {
                                            addTarget(reader.surface)
                                            set(
                                                CaptureRequest.FLASH_MODE,
                                                CaptureRequest.FLASH_MODE_OFF,
                                            )
                                        }.build()
                                        s.capture(request, null, handler)
                                    } catch (e: Exception) {
                                        finish(null)
                                    }
                                }

                                override fun onConfigureFailed(s: CameraCaptureSession) {
                                    if (!resources.attachSession(s)) return
                                    finish(null)
                                }
                            },
                            handler,
                        )
                    } catch (e: Exception) {
                        finish(null)
                    }
                }

                override fun onDisconnected(cameraDevice: CameraDevice) {
                    if (!resources.attachDevice(cameraDevice)) return
                    finish(null)
                }

                override fun onError(cameraDevice: CameraDevice, error: Int) {
                    if (!resources.attachDevice(cameraDevice)) return
                    finish(null)
                }
            }, handler)
        } catch (e: Exception) {
            finish(null)
        }

        cont.invokeOnCancellation { finish(null) }
    }

    private companion object {
        private const val TAG = "IntruderPhotoManager"
        private const val CAPTURE_TIMEOUT_MS = 5000L
    }
}
