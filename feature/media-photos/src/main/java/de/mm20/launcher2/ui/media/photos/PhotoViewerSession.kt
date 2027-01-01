package de.mm20.launcher2.ui.media.photos

import android.content.Context
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Private, bounded cache of a gallery selection; no large data goes through Binder. */
object PhotoViewerSession {
    const val EXTRA = "de.mm20.launcher2.photos.SESSION"
    private const val MAX_BYTES = 24 * 1024 * 1024
    private const val MAX_ITEMS = 100_000
    data class Selection(val items: List<PhotoItem>, val start: Int)
    private fun dir(context: Context) = File(context.cacheDir, "photo-sessions").apply { mkdirs() }
    private fun file(context: Context, token: String): File {
        require(runCatching { UUID.fromString(token).toString() == token }.getOrDefault(false))
        return File(dir(context), "$token.json")
    }

    /** Call off the main thread. Retain only URI and MIME, not filenames or location metadata. */
    fun store(context: Context, items: List<PhotoItem>, start: Int): String {
        require(items.size in 1..MAX_ITEMS)
        val folder = dir(context)
        val expiry = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        folder.listFiles()?.sortedByDescending { it.lastModified() }?.forEachIndexed { index, old ->
            if (index >= 4 || old.lastModified() < expiry) old.delete()
        }
        val token = UUID.randomUUID().toString()
        val entries = JSONArray()
        items.forEach { item -> entries.put(JSONArray().put(item.uri.toString()).put(item.mime)) }
        val bytes = JSONObject().put("start", start).put("items", entries).toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES)
        val target = AtomicFile(file(context, token))
        val stream = target.startWrite()
        try { stream.write(bytes); target.finishWrite(stream) }
        catch (error: Throwable) { target.failWrite(stream); throw error }
        return token
    }

    /** Call off the main thread. Missing or evicted cache falls back to the bounded Intent window. */
    fun load(context: Context, token: String?): Selection? = runCatching {
        if (token == null) return null
        // Resolve an existing cache entry, not a path constructed from Intent data.
        if (runCatching { UUID.fromString(token).toString() == token }.getOrDefault(false).not()) return null
        val folder = dir(context).canonicalFile
        val source = folder.listFiles()?.firstOrNull { it.name == "$token.json" } ?: return null
        if (source.canonicalFile != source.absoluteFile || source.parentFile != folder) return null
        if (!source.isFile || source.length() > MAX_BYTES) return null
        if (source.lastModified() < System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000) {
            source.delete()
            return null
        }
        val root = JSONObject(AtomicFile(source).readFully().toString(Charsets.UTF_8))
        val entries = root.getJSONArray("items")
        require(entries.length() in 1..MAX_ITEMS)
        val items = (0 until entries.length()).map { i ->
            val row = entries.getJSONArray(i)
            val uri = Uri.parse(row.getString(0))
            require(uri.scheme == "content" && uri.authority == "media")
            PhotoItem(uri, "", "", 0, row.getString(1))
        }
        // Recheck MediaStore access: a selection can outlive a partial permission grant.
        val allowed = HashSet<String>()
        val projection = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE)
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
        val args = arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(), MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
        val cursor = context.contentResolver.query(MediaStore.Files.getContentUri("external"), projection, selection, args, null)
            ?: error("MediaStore returned no cursor")
        cursor.use {
            while (it.moveToNext()) {
                val base = if (it.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                allowed.add(ContentUris.withAppendedId(base, it.getLong(0)).toString())
            }
        }
        val start = root.getInt("start").coerceIn(0, items.lastIndex)
        val filtered = items.filter { it.uri.toString() in allowed }
        val adjusted = items.take(start).count { it.uri.toString() in allowed }.coerceAtMost((filtered.size - 1).coerceAtLeast(0))
        Selection(filtered, adjusted)
    }.getOrNull()
}
