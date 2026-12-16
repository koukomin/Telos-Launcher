package de.mm20.launcher2.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.LruCache
import android.app.ActivityManager
import android.content.Context
import androidx.core.graphics.withScale
import de.mm20.launcher2.ktx.drawWithColorFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import palettes.TonalPalette

sealed interface LauncherIcon

data class LauncherIconRenderSettings(
    val size: Int,
    val fgThemeColor: Int,
    val bgThemeColor: Int,
    val fgTone: Int,
    val bgTone: Int,
)

/** A small, byte-bounded cache shared by launcher surfaces. Visible bitmaps remain owned by their UI. */
object RenderedLauncherIconCache {
    private data class Key(val icon: Any, val settings: LauncherIconRenderSettings)
    private val cache = object : LruCache<Key, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap): Int = value.allocationByteCount
    }
    private var automatic = false
    private var revision = 0L
    private val mutableLimit = MutableStateFlow(4 * 1024 * 1024)
    val limit = mutableLimit.asStateFlow()

    @Synchronized fun setAutomatic(enabled: Boolean) {
        automatic = enabled
        revision++
    }

    /** Called away from the UI thread when the launcher resumes or the setting changes. */
    fun refreshBudget(context: Context) {
        val startingRevision = synchronized(this) { ++revision }
        val manager = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        val read = runCatching { manager?.getMemoryInfo(info); manager != null }.getOrDefault(false)
        val memoryClass = runCatching { manager?.memoryClass ?: 0 }.getOrDefault(0)
        val lowRam = runCatching { manager?.isLowRamDevice == true }.getOrDefault(false)
        synchronized(this) {
            if (startingRevision != revision) return
            val budget = de.mm20.launcher2.base.DevicePerformanceProfile.renderedIconCacheBudget(
                automatic, memoryClass, lowRam, if (read) info.totalMem else 0,
                if (read) info.availMem else 0, if (read) info.threshold else 0,
                read && info.lowMemory,
            )
            cache.resize(budget)
            mutableLimit.value = budget
        }
    }

    @Synchronized fun onMemoryPressure() {
        revision++
        if (automatic) {
            val budget = minOf(cache.maxSize(), 1024 * 1024)
            cache.resize(budget)
            mutableLimit.value = budget
        }
        cache.evictAll()
    }

    fun sizeBytes(): Int = cache.size()
    fun limitBytes(): Int = cache.maxSize()

    internal fun get(icon: Any, settings: LauncherIconRenderSettings): Bitmap? = cache.get(Key(icon, settings))
    internal fun put(icon: Any, settings: LauncherIconRenderSettings, bitmap: Bitmap) {
        cache.put(Key(icon, settings), bitmap)
    }

    fun clear() = cache.evictAll()
}

data class StaticLauncherIcon(
    val foregroundLayer: LauncherIconLayer,
    val backgroundLayer: LauncherIconLayer,
) : LauncherIcon {
    private val bitmapCacheKey = Any()
    private val renderSemaphore = Semaphore(1)

    fun getCachedBitmap(settings: LauncherIconRenderSettings): Bitmap? {
        return RenderedLauncherIconCache.get(bitmapCacheKey, settings)
    }

    /**
     * Render this icon to a bitmap.
     */
    suspend fun render(settings: LauncherIconRenderSettings): Bitmap {
        getCachedBitmap(settings)?.let { return it }
        val bmp = withContext(Dispatchers.Default) {
            renderSemaphore.withPermit {
                // Another caller may have rendered these settings while this one waited.
                getCachedBitmap(settings)?.let { return@withPermit it }
                // INVARIANT: Never redraw a bitmap already published to a UI surface.
                val bmp = Bitmap.createBitmap(settings.size, settings.size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawRect(
                    Rect(0, 0, canvas.width, canvas.height), Paint().apply {
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    })
                renderLayer(canvas, backgroundLayer, settings.bgThemeColor, settings.bgTone)
                renderLayer(canvas, foregroundLayer, settings.fgThemeColor, settings.fgTone)
                RenderedLauncherIconCache.put(bitmapCacheKey, settings, bmp)
                bmp
            }
        }
        return bmp
    }

    private fun renderLayer(canvas: Canvas, layer: LauncherIconLayer, themeColor: Int, tone: Int) {
        when(layer) {
            is ColorLayer -> {
                val paint = Paint()
                paint.color = if (layer.color == 0) themeColor else getTone(layer.color, tone)
                canvas.drawRect(Rect(0, 0, canvas.width, canvas.height), paint)
            }
            is StaticIconLayer -> {
                canvas.withScale(
                    layer.scale,
                    layer.scale,
                    canvas.width / 2f,
                    canvas.height / 2f,
                ) {
                    layer.icon.bounds = Rect(0, 0, canvas.width, canvas.height)
                    layer.icon.draw(canvas)
                }
            }
            is TintedIconLayer -> {
                val color = if (layer.color == 0) themeColor else getTone(layer.color, tone)
                canvas.withScale(
                    layer.scale,
                    layer.scale,
                    canvas.width / 2f,
                    canvas.height / 2f,
                ) {
                    layer.icon.bounds = Rect(0, 0, canvas.width, canvas.height)
                    layer.icon.drawWithColorFilter(canvas,
                        PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
                    )
                }
            }
            is BitmapLayer -> {
                // hardware() previews can later be rendered again (including inside folder grids).
                // Canvas(Bitmap) is software-only. Keep the shared GPU source intact and read back
                // just this layer for the off-main composition, rather than disabling GPU icons.
                val source = layer.bitmap
                val drawable = if (source.config == Bitmap.Config.HARDWARE) {
                    checkNotNull(source.copy(Bitmap.Config.ARGB_8888, false))
                } else source
                try {
                    val scale = minOf(canvas.width.toFloat() / drawable.width, canvas.height.toFloat() / drawable.height)
                    canvas.withScale(scale, scale, canvas.width / 2f, canvas.height / 2f) {
                        canvas.drawBitmap(drawable, canvas.width / 2f - drawable.width / 2f, canvas.height / 2f - drawable.height / 2f, null)
                    }
                } finally {
                    if (drawable !== source) drawable.recycle()
                }
            }
            is TextLayer -> {
                val paint = Paint().apply {
                    color = if (layer.color == 0) themeColor else getTone(layer.color, tone)
                    textSize = canvas.width * 0.6f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(layer.text, canvas.width / 2f, canvas.height / 2f - (paint.descent() + paint.ascent()) / 2, paint)
            }
            is GridLayer -> {
                val size = canvas.width / 2
                layer.layers.take(4).forEachIndexed { index, subLayer ->
                    val left = (index % 2) * size
                    val top = (index / 2) * size
                    canvas.save()
                    canvas.translate(left.toFloat(), top.toFloat())
                    canvas.clipRect(0, 0, size, size)
                    // We need a sub-canvas or scaling
                    canvas.scale(0.5f, 0.5f)
                    renderLayer(canvas, subLayer, themeColor, tone)
                    canvas.restore()
                }
            }
            else -> {}
        }
    }

    private fun getTone(argb: Int, tone: Int): Int {
        return TonalPalette
            .fromInt(argb)
            .tone(tone)
    }

    suspend fun hardware(): StaticLauncherIcon = withContext(Dispatchers.Default) {
        val bmp = render(LauncherIconRenderSettings(192, 0, 0, 10, 90))
        if (bmp.config != Bitmap.Config.HARDWARE) {
            val hBmp = bmp.copy(Bitmap.Config.HARDWARE, false)
            if (hBmp != null) {
                return@withContext StaticLauncherIcon(BitmapLayer(hBmp), TransparentLayer)
            }
        }
        this@StaticLauncherIcon
    }
}

interface DynamicLauncherIcon : LauncherIcon {
    suspend fun getIcon(time: Long): StaticLauncherIcon
}
