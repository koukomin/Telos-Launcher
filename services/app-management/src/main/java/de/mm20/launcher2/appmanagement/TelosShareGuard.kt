package de.mm20.launcher2.appmanagement

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Parcelable
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

object TelosShareGuard {

    private fun getCacheDir(context: Context): File {
        val dir = File(context.cacheDir, "share_guard")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Purges stale files from the share guard cache.
     */
    fun clearCache(context: Context) {
        val dir = getCacheDir(context)
        dir.listFiles()?.forEach { it.delete() }
    }

    suspend fun processIntent(context: Context, intent: Intent): Intent = withContext(Dispatchers.IO) {
        val processedIntent = Intent(intent)
        var modified = false

        // 1. Sanitize text/URLs
        if (intent.hasExtra(Intent.EXTRA_TEXT)) {
            val originalText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (originalText != null && originalText.trim().isNotEmpty()) {
                val words = java.util.regex.Pattern.compile("\\s+").split(originalText)
                val sanitizedWords = java.util.ArrayList<String>()
                for (w in words) {
                    val word = w as String
                    val lw = java.lang.String(word).toLowerCase(java.util.Locale.ROOT)
                    if (lw.startsWith("http://") || lw.startsWith("https://")) {
                        sanitizedWords.add(TelosUrlSanitizer.sanitizeUrl(word))
                    } else {
                        sanitizedWords.add(word)
                    }
                }
                val sanitizedText = android.text.TextUtils.join(" ", sanitizedWords)
                if (originalText != sanitizedText) {
                    processedIntent.putExtra(Intent.EXTRA_TEXT, sanitizedText)
                    modified = true
                }
            }
        }

        // 2. Scrub EXIF from Images
        val urisToScrub = mutableListOf<Uri>()
        if (intent.action == Intent.ACTION_SEND && intent.hasExtra(Intent.EXTRA_STREAM)) {
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { urisToScrub.add(it) }
        } else if (intent.action == Intent.ACTION_SEND_MULTIPLE && intent.hasExtra(Intent.EXTRA_STREAM)) {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { urisToScrub.addAll(it) }
        }

        if (urisToScrub.isNotEmpty()) {
            val scrubbedUris = mutableListOf<Uri>()
            for (uri in urisToScrub) {
                val mimeType = context.contentResolver.getType(uri)
                if (mimeType?.startsWith("image/") == true) {
                    val scrubbedUri = scrubExif(context, uri)
                    if (scrubbedUri != uri) {
                        modified = true
                    }
                    scrubbedUris.add(scrubbedUri)
                } else {
                    scrubbedUris.add(uri)
                }
            }

            if (modified) {
                if (intent.action == Intent.ACTION_SEND) {
                    processedIntent.putExtra(Intent.EXTRA_STREAM, scrubbedUris.firstOrNull())
                } else if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
                    processedIntent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Parcelable>(scrubbedUris))
                }
                processedIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        processedIntent.putExtra("telos_share_guard_processed", modified)
        processedIntent
    }

    private fun scrubExif(context: Context, uri: Uri): Uri {
        return try {
            val cacheDir = getCacheDir(context)
            val tempFile = File(cacheDir, "scrubbed_${UUID.randomUUID()}.jpg")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }

            val exif = ExifInterface(tempFile.absolutePath)

            // Preserve orientation
            val orientation = exif.getAttribute(ExifInterface.TAG_ORIENTATION)

            // Clear all potentially sensitive tags
            val tagsToRemove = listOf(
                ExifInterface.TAG_GPS_LATITUDE,
                ExifInterface.TAG_GPS_LONGITUDE,
                ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE,
                ExifInterface.TAG_GPS_ALTITUDE_REF,
                ExifInterface.TAG_GPS_TIMESTAMP,
                ExifInterface.TAG_GPS_DATESTAMP,
                ExifInterface.TAG_GPS_PROCESSING_METHOD,
                ExifInterface.TAG_DATETIME,
                ExifInterface.TAG_DATETIME_ORIGINAL,
                ExifInterface.TAG_DATETIME_DIGITIZED,
                ExifInterface.TAG_MAKE,
                ExifInterface.TAG_MODEL,
                ExifInterface.TAG_SOFTWARE,
                ExifInterface.TAG_ARTIST,
                ExifInterface.TAG_USER_COMMENT
            )

            var modified = false
            for (tag in tagsToRemove) {
                if (exif.getAttribute(tag) != null) {
                    exif.setAttribute(tag, null)
                    modified = true
                }
            }

            if (orientation != null) {
                exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation)
            }

            if (modified) {
                exif.saveAttributes()
                androidx.core.content.FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    tempFile
                )
            } else {
                tempFile.delete() // No EXIF changes needed
                uri
            }
        } catch (e: Exception) {
            uri // Fallback to original URI on error
        }
    }
}
