package de.mm20.launcher2.ui.screenrec

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

internal data class ScreenRecording(val uri: Uri, val name: String, val modified: Long, val durationMs: Long, val size: Long)

internal fun queryRecordings(context: Context): List<ScreenRecording> {
    val result = mutableListOf<ScreenRecording>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val projection = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE,
        )
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection,
            "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?",
            arrayOf(Environment.DIRECTORY_MOVIES + "/Telos%", "Screen_%"),
            "${MediaStore.Video.Media.DATE_MODIFIED} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                result += ScreenRecording(
                    ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(0)),
                    c.getString(1) ?: continue, c.getLong(2) * 1000, c.getLong(3), c.getLong(4),
                )
            }
        }
    } else {
        File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Telos").listFiles()
            ?.filter { it.extension == "mp4" && it.length() > 0 }
            ?.sortedByDescending { it.lastModified() }
            ?.forEach { result += ScreenRecording(Uri.fromFile(it), it.name, it.lastModified(), 0L, it.length()) }
    }
    return result
}
