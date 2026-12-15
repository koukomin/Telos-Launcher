package de.mm20.launcher2.ui.weather

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.AtomicFile
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal fun weatherPhotoFile(context: Context) = File(context.noBackupFilesDir, "weather-background.jpg")

/** Keep just a bounded, re-encoded local copy; the selected URI and its metadata are not retained. */
internal suspend fun storeWeatherPhoto(context: Context, uri: Uri): Unit = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val decoded = context.imageLoader.execute(
        ImageRequest.Builder(context)
            .data(uri)
            .size(1280)
            .allowHardware(false)
            .diskCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
    ) as? SuccessResult ?: throw IOException("Unable to decode weather photo")
    val bitmap = decoded.drawable.toBitmap(config = Bitmap.Config.ARGB_8888)
    val file = AtomicFile(weatherPhotoFile(context))
    val stream = file.startWrite()
    try {
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream)) throw IOException("Unable to save weather photo")
        file.finishWrite(stream)
    } catch (error: Exception) {
        file.failWrite(stream)
        throw error
    }
}

internal suspend fun hasWeatherPhoto(context: Context): Boolean = withContext(Dispatchers.IO) {
    weatherPhotoFile(context).isFile
}

internal suspend fun clearWeatherPhoto(context: Context): Unit = withContext(Dispatchers.IO) {
    AtomicFile(weatherPhotoFile(context)).delete()
}
