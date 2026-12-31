package de.mm20.launcher2.ui.media.docs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

enum class PdfReadingTheme(val id: String) {
    Light("light"),
    Sepia("sepia"),
    NightInvert("night"),
    ;

    fun next(): PdfReadingTheme = when (this) {
        Light -> Sepia
        Sepia -> NightInvert
        NightInvert -> Light
    }

    fun toColorFilter(): ColorFilter? = when (this) {
        Light -> null
        Sepia -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0.95f, 0f, 0f, 0f, 12f,
                    0f, 0.89f, 0f, 0f, 4f,
                    0f, 0f, 0.74f, 0f, -10f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        NightInvert -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
}

data class ReadingProgress(
    val docKey: String,
    val title: String,
    val page: Int,
    val totalPages: Int,
    val updatedAtMs: Long,
) {
    val fraction: Float get() = if (totalPages <= 0) 0f else ((page + 1).toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
}

data class TelosViewState(
    val pdfTheme: PdfReadingTheme = PdfReadingTheme.Light,
    val comicRtl: Boolean = false,
    val codeLineNumbers: Boolean = true,
    val markdownPreview: Boolean = false,
    val stripExifOnShare: Boolean = true,
    val gridColumns: Int = 3,
)

object TelosViewPreferences {
    private const val PREFS = "telos_view_2026"
    private const val KEY_PDF_THEME = "pdf_theme"
    private const val KEY_COMIC_RTL = "comic_rtl"
    private const val KEY_LINE_NUMBERS = "line_numbers"
    private const val KEY_MD_PREVIEW = "md_preview"
    private const val KEY_STRIP_EXIF = "strip_exif"
    private const val KEY_GRID_COLS = "grid_cols"
    private const val KEY_PROGRESS = "reading_progress_json"
    private const val KEY_BOOKMARKS_PREFIX = "bookmarks_"

    private val _state = MutableStateFlow(TelosViewState())
    val state: StateFlow<TelosViewState> = _state.asStateFlow()

    fun load(context: Context): TelosViewState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val themeId = prefs.getString(KEY_PDF_THEME, PdfReadingTheme.Light.id)
        val theme = PdfReadingTheme.entries.firstOrNull { it.id == themeId } ?: PdfReadingTheme.Light
        val loaded = TelosViewState(
            pdfTheme = theme,
            comicRtl = prefs.getBoolean(KEY_COMIC_RTL, false),
            codeLineNumbers = prefs.getBoolean(KEY_LINE_NUMBERS, true),
            markdownPreview = prefs.getBoolean(KEY_MD_PREVIEW, false),
            stripExifOnShare = prefs.getBoolean(KEY_STRIP_EXIF, true),
            gridColumns = prefs.getInt(KEY_GRID_COLS, 3).coerceIn(2, 5),
        )
        _state.value = loaded
        return loaded
    }

    fun setPdfTheme(context: Context, theme: PdfReadingTheme) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PDF_THEME, theme.id).apply()
        _state.value = _state.value.copy(pdfTheme = theme)
    }

    fun setComicRtl(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_COMIC_RTL, enabled).apply()
        _state.value = _state.value.copy(comicRtl = enabled)
    }

    fun setCodeLineNumbers(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_LINE_NUMBERS, enabled).apply()
        _state.value = _state.value.copy(codeLineNumbers = enabled)
    }

    fun setMarkdownPreview(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_MD_PREVIEW, enabled).apply()
        _state.value = _state.value.copy(markdownPreview = enabled)
    }

    fun setStripExifOnShare(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_STRIP_EXIF, enabled).apply()
        _state.value = _state.value.copy(stripExifOnShare = enabled)
    }

    fun setGridColumns(context: Context, cols: Int) {
        val clamped = cols.coerceIn(2, 5)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_GRID_COLS, clamped).apply()
        _state.value = _state.value.copy(gridColumns = clamped)
    }

    fun saveReadingProgress(context: Context, docKey: String, title: String, page: Int, totalPages: Int) {
        if (docKey.isBlank() || totalPages <= 0) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = parseProgressJson(prefs.getString(KEY_PROGRESS, null).orEmpty())
            .filterNot { it.docKey == docKey }
        val updated = (listOf(ReadingProgress(docKey, title, page, totalPages, System.currentTimeMillis())) + existing).take(12)
        prefs.edit().putString(KEY_PROGRESS, serializeProgressJson(updated)).apply()
    }

    fun getRecentReadingProgress(context: Context): List<ReadingProgress> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return parseProgressJson(prefs.getString(KEY_PROGRESS, null).orEmpty())
    }

    fun toggleBookmark(context: Context, docKey: String, page: Int): Set<Int> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = KEY_BOOKMARKS_PREFIX + docKey.hashCode()
        val current = prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toMutableSet()
        if (!current.add(page)) current.remove(page)
        prefs.edit().putStringSet(key, current.map { it.toString() }.toSet()).apply()
        return current
    }

    fun getBookmarks(context: Context, docKey: String): Set<Int> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = KEY_BOOKMARKS_PREFIX + docKey.hashCode()
        return prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
    }

    internal fun serializeProgressJson(items: List<ReadingProgress>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("k", item.docKey)
                    put("t", item.title)
                    put("p", item.page)
                    put("n", item.totalPages)
                    put("u", item.updatedAtMs)
                },
            )
        }
        return arr.toString()
    }

    internal fun parseProgressJson(raw: String): List<ReadingProgress> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        ReadingProgress(
                            docKey = o.optString("k"),
                            title = o.optString("t"),
                            page = o.optInt("p", 0),
                            totalPages = o.optInt("n", 0),
                            updatedAtMs = o.optLong("u", 0L),
                        ),
                    )
                }
            }.filter { it.docKey.isNotBlank() && it.totalPages > 0 }
        }.getOrDefault(emptyList())
    }

    /** Re-encodes an image into a clean cache file with all EXIF/GPS metadata stripped. */
    suspend fun stripExifToTempFile(context: Context, uri: Uri, displayName: String): File? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
            val dir = File(context.cacheDir, "exif-stripped").apply { mkdirs() }
            val isPng = displayName.endsWith(".png", ignoreCase = true)
            val ext = if (isPng) "png" else "jpg"
            val safeBase = displayName.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9._-]"), "_").take(64).ifBlank { "photo" }
            val out = File(dir, "${safeBase}_clean.$ext")
            FileOutputStream(out).use { fos ->
                bmp.compress(if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, fos)
            }
            bmp.recycle()
            out
        }.getOrNull()
    }
}
