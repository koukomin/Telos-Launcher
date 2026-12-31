package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.CameraRawCapture
import de.mm20.launcher2.services.camera.renderRawPixel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.work.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Only the optional derivative is queued. Both camera originals already exist. */
class RawRenderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        internal fun enqueue(context: Context, dng: Uri, jpeg: Uri) {
            val request = OneTimeWorkRequestBuilder<RawRenderWorker>()
                .setInputData(workDataOf("raw" to dng.toString(), "jpeg" to jpeg.toString()))
                .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "camera-raw-render", ExistingWorkPolicy.APPEND_OR_REPLACE, request
            ).result.get()
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (android.os.Build.VERSION.SDK_INT < 29 || runAttemptCount > 2) return@withContext Result.success()
        val raw = Uri.parse(requireNotNull(inputData.getString("raw")))
        val jpeg = Uri.parse(requireNotNull(inputData.getString("jpeg")))
        val resolver = applicationContext.contentResolver
        var tmp: File? = null
        try {
            val name = "TELOS_HDR_$id.jpg"
            val images = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val exists = resolver.query(images, arrayOf("_id"),
                "_display_name = ? AND relative_path = ? AND is_pending = 0",
                arrayOf(name, "DCIM/TelosCamera/"), null)?.use { it.moveToFirst() }
                ?: throw java.io.IOException("No media cursor")
            if (exists) return@withContext Result.success(workDataOf("rendered" to true))
            val sensor = resolver.openInputStream(raw)?.use { ExifInterface(it) }
            val source = ImageDecoder.createSource(resolver, raw)
            val photo = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
                var sample = 1
                while (info.size.width.toLong() * info.size.height / sample / sample > 5_000_000L) sample *= 2
                decoder.setTargetSampleSize(sample)
            }
            val orientation = CameraImageSizing.renderOrientation(
                sensor?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) ?: 1,
                sensor?.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0) ?: 0,
                sensor?.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0) ?: 0,
                photo.width, photo.height,
            )
            val file = File.createTempFile("camera-export", ".tmp", applicationContext.cacheDir).also { tmp = it }
            try {
                withContext(Dispatchers.Default) {
                    val lut = CameraColorLut.natural
                    val row = IntArray(photo.width)
                    for (y in 0 until photo.height) {
                        ensureActive()
                        photo.getPixels(row, 0, row.size, 0, y, row.size, 1)
                        var left = row[0]
                        for (x in row.indices) {
                            val current = row[x]
                            val right = if (x == row.lastIndex) current else row[x + 1]
                            row[x] = lut.transform(renderRawPixel(current, left, right))
                            left = current
                        }
                        photo.setPixels(row, 0, row.size, 0, y, row.size, 1)
                    }
                }
                file.outputStream().use { check(photo.compress(Bitmap.CompressFormat.JPEG, 96, it)) }
            } finally { photo.recycle() }
            val original = resolver.openInputStream(jpeg)?.use { ExifInterface(it) }
            val exif = ExifInterface(file)
            for (tag in listOf(ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME,
                ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_F_NUMBER)) {
                original?.getAttribute(tag)?.let { exif.setAttribute(tag, it) }
            }
            for (tag in listOf(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_EXPOSURE_TIME)) {
                sensor?.getAttribute(tag)?.let { exif.setAttribute(tag, it) }
            }
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            exif.saveAttributes()
            ensureActive()
            (resolver.openFileDescriptor(raw, "r") ?: throw java.io.IOException("Missing DNG")).use {
                CameraRawCapture.save(applicationContext, name, "image/jpeg") { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
            }
            Result.success(workDataOf("rendered" to true))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.w("RawRender", "Optional JPEG render failed", failure)
            // Terminal failures must not poison subsequent work in this chain.
            if (failure is java.io.IOException && failure !is java.io.FileNotFoundException && runAttemptCount < 2)
                Result.retry() else Result.success(workDataOf("rendered" to false))
        } finally { tmp?.delete() }
    }
}
