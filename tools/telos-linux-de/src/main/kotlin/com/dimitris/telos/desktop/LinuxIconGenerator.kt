package com.dimitris.telos.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * On-the-fly icon engine for Linux, Flatpak, Snap, Android & Telos Virtual apps.
 *
 * 1. Loads real raster icons (PNG/JPG/WEBP) or converts SVG via rsvg-convert into ~/.cache/telos-desktop/icons.
 * 2. Caches decoded ImageBitmaps in a bounded LRU map (max 180 entries) to keep RAM usage tiny.
 * 3. When an icon file is missing or unsupported, generates a vibrant adaptive gradient squircle
 *    with a smart category glyph or crisp monogram — identical in spirit to Telos on Android.
 */
object LinuxIconGenerator {
    private const val MAX_CACHE_ENTRIES = 180
    private val cacheLock = Any()
    private val bitmapCache = object : LinkedHashMap<String, ImageBitmap?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap?>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    private val iconCacheDir: File by lazy {
        val dir = File(System.getProperty("user.home"), ".cache/telos-desktop/icons")
        dir.mkdirs()
        dir
    }

    // Curated high-contrast Windows 11 / Fluent-inspired gradient pairs
    private val PALETTES: List<Pair<Color, Color>> = listOf(
        Color(0xFF0067C0) to Color(0xFF4CC2FF), // Fluent Azure
        Color(0xFF6366F1) to Color(0xFFA78BFA), // Telos Indigo
        Color(0xFF059669) to Color(0xFF34D399), // Emerald
        Color(0xFF0891B2) to Color(0xFF22D3EE), // Cyan
        Color(0xFF7C3AED) to Color(0xFFC084FC), // Violet
        Color(0xFFEA580C) to Color(0xFFFBBF24), // Solar Amber
        Color(0xFFE11D48) to Color(0xFFFB7185), // Rose
        Color(0xFF0F766E) to Color(0xFF2DD4BF), // Teal
        Color(0xFF2563EB) to Color(0xFF60A5FA), // Royal Blue
        Color(0xFF4F46E5) to Color(0xFF818CF8), // Electric Iris
        Color(0xFFD97706) to Color(0xFFFCD34D), // Gold
        Color(0xFF9333EA) to Color(0xFFE879F9), // Magenta
    )

    fun clearCache() {
        synchronized(cacheLock) {
            bitmapCache.clear()
        }
    }

    fun loadBitmapSync(app: DesktopApp): ImageBitmap? {
        val path = app.iconPath ?: return null
        if (path.isBlank()) return null

        synchronized(cacheLock) {
            if (bitmapCache.containsKey(path)) return bitmapCache[path]
        }

        val decoded = try {
            val file = File(path)
            if (!file.exists() || !file.isFile) {
                null
            } else {
                when (file.extension.lowercase()) {
                    "png", "jpg", "jpeg", "bmp", "gif" -> decodeAndScale(file)
                    "svg" -> rasterizeSvgIfPossible(file)?.let { decodeAndScale(it) }
                    else -> null
                }
            }
        } catch (_: Exception) {
            null
        }

        synchronized(cacheLock) {
            bitmapCache[path] = decoded
        }
        return decoded
    }

    private fun decodeAndScale(file: File, targetPx: Int = 96): ImageBitmap? {
        val raw = ImageIO.read(file) ?: return null
        val scaled = if (raw.width > targetPx || raw.height > targetPx) {
            val img = BufferedImage(targetPx, targetPx, BufferedImage.TYPE_INT_ARGB)
            val g = img.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.drawImage(raw, 0, 0, targetPx, targetPx, null)
            g.dispose()
            img
        } else {
            raw
        }
        return scaled.toComposeImageBitmap()
    }

    private fun rasterizeSvgIfPossible(svgFile: File): File? {
        val hash = abs((svgFile.absolutePath + ":" + svgFile.lastModified()).hashCode()).toString(16)
        val cachedPng = File(iconCacheDir, "svg-$hash.png")
        if (cachedPng.exists() && cachedPng.length() > 0L) return cachedPng
        return when {
            AndroidRuntimeManager.commandExists("rsvg-convert") -> {
                val res = AndroidRuntimeManager.runCaptureWithTimeout(
                    listOf("rsvg-convert", "-w", "96", "-h", "96", "-o", cachedPng.absolutePath, svgFile.absolutePath),
                    timeoutSeconds = 3,
                )
                if (res != null && res.first == 0 && cachedPng.exists()) cachedPng else null
            }
            AndroidRuntimeManager.commandExists("inkscape") -> {
                val res = AndroidRuntimeManager.runCaptureWithTimeout(
                    listOf("inkscape", "-w", "96", "-h", "96", "--export-filename=${cachedPng.absolutePath}", svgFile.absolutePath),
                    timeoutSeconds = 4,
                )
                if (res != null && res.first == 0 && cachedPng.exists()) cachedPng else null
            }
            else -> null
        }
    }

    fun pickPalette(app: DesktopApp): Pair<Color, Color> {
        return when (app.virtualId) {
            "files" -> Color(0xFF0078D4) to Color(0xFF60CDFF)
            "calculator" -> Color(0xFF059669) to Color(0xFF6CCB5F)
            "notes" -> Color(0xFFD97706) to Color(0xFFFBBF24)
            "android-hub" -> Color(0xFF16A34A) to Color(0xFF4ADE80)
            "system" -> Color(0xFF4F46E5) to Color(0xFF60CDFF)
            "network" -> Color(0xFF0284C7) to Color(0xFF22D3EE)
            else -> {
                val seed = abs((app.id.ifBlank { app.name }).hashCode())
                PALETTES[seed % PALETTES.size]
            }
        }
    }

    fun inferGlyph(app: DesktopApp): ImageVector? {
        when (app.virtualId) {
            "files" -> return Icons.Rounded.FolderOpen
            "calculator" -> return Icons.Rounded.Calculate
            "notes" -> return Icons.Rounded.EditNote
            "android-hub" -> return Icons.Rounded.Android
            "system" -> return Icons.Rounded.Memory
            "network" -> return Icons.Rounded.Wifi
        }
        val cats = app.categories.map { it.lowercase() }
        val lower = app.name.lowercase()
        return when {
            cats.any { it.contains("webbrowser") } || lower.contains("firefox") || lower.contains("chrom") || lower.contains("brave") -> Icons.Rounded.Language
            cats.any { it.contains("terminal") } || lower.contains("terminal") || lower.contains("konsole") || lower.contains("kitty") || lower.contains("alacritty") || lower == "foot" -> Icons.Rounded.Terminal
            cats.any { it.contains("ide") || it.contains("development") } || lower.contains("code") || lower.contains("studio") || lower.contains("vim") -> Icons.Rounded.Code
            cats.any { it.contains("filemanager") } || lower.contains("dolphin") || lower.contains("nautilus") || lower.contains("thunar") -> Icons.Rounded.Folder
            cats.any { it.contains("audio") || it.contains("music") } || lower.contains("spotify") || lower.contains("music") || lower.contains("vlc") -> Icons.Rounded.MusicNote
            cats.any { it.contains("video") } || lower.contains("mpv") || lower.contains("obs") -> Icons.Rounded.Movie
            cats.any { it.contains("game") } || lower.contains("steam") || lower.contains("lutris") -> Icons.Rounded.SportsEsports
            cats.any { it.contains("graphics") || it.contains("photography") } || lower.contains("gimp") || lower.contains("blender") -> Icons.Rounded.Palette
            cats.any { it.contains("chat") || it.contains("instantmessaging") || it.contains("email") } || lower.contains("discord") || lower.contains("telegram") || lower.contains("thunderbird") -> Icons.Rounded.Forum
            cats.any { it.contains("network") } -> Icons.Rounded.Wifi
            cats.any { it.contains("office") || it.contains("wordprocessor") } || lower.contains("libreoffice") -> Icons.Rounded.Description
            cats.any { it.contains("settings") } -> Icons.Rounded.Settings
            cats.any { it.contains("security") } || lower.contains("keepass") || lower.contains("bitwarden") -> Icons.Rounded.Security
            cats.any { it.contains("science") || it.contains("math") } -> Icons.Rounded.Science
            app.source == AppSource.ANDROID -> Icons.Rounded.Android
            app.source == AppSource.FLATPAK -> Icons.Rounded.Inventory2
            app.source == AppSource.SNAP -> Icons.Rounded.Extension
            else -> null
        }
    }

    fun monogram(name: String): String {
        val parts = name.trim().split(Regex("[\\s._-]+")).filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> (parts[0].first().uppercase() + parts[1].first().uppercase())
            parts.isNotEmpty() -> parts[0].take(2).uppercase()
            else -> "A"
        }
    }
}

/**
 * Composable rendering either the real Linux app icon (scaled + rounded squircle)
 * or a procedural Telos adaptive gradient icon generated on the fly.
 */
@Composable
fun AppIconBadge(
    app: DesktopApp,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, app.iconPath, app.id) {
        value = if (app.iconPath != null) {
            withContext(Dispatchers.IO) { LinuxIconGenerator.loadBitmapSync(app) }
        } else null
    }
    val shape = RoundedCornerShape((size.value * 0.27f).dp)
    val (c1, c2) = remember(app.id, app.virtualId) { LinuxIconGenerator.pickPalette(app) }
    val glyph = remember(app.id, app.categories, app.source, app.virtualId) {
        if (app.source == AppSource.VIRTUAL || bitmap == null) LinuxIconGenerator.inferGlyph(app) else null
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                if (bitmap != null && app.source != AppSource.VIRTUAL) {
                    Brush.linearGradient(listOf(Color(0xFF282D38), Color(0xFF1F232C)))
                } else {
                    Brush.linearGradient(listOf(c1, c2))
                }
            )
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null && app.source != AppSource.VIRTUAL) {
            Image(
                bitmap = bmp,
                contentDescription = app.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().clip(shape),
            )
        } else {
            // Subtle glossy adaptive icon highlight mimicking Telos Android icons
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                        startY = 0f,
                        endY = this.size.height * 0.55f,
                    ),
                    cornerRadius = CornerRadius(this.size.width * 0.26f, this.size.width * 0.26f),
                    size = Size(this.size.width, this.size.height * 0.52f),
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.14f),
                    radius = this.size.width * 0.42f,
                    center = Offset(this.size.width * 0.78f, this.size.height * 0.85f),
                )
            }
            if (glyph != null) {
                Icon(
                    imageVector = glyph,
                    contentDescription = app.name,
                    tint = Color.White,
                    modifier = Modifier.size((size.value * 0.52f).dp),
                )
            } else {
                Text(
                    text = LinuxIconGenerator.monogram(app.name),
                    fontSize = (size.value * 0.36f).sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
    }
}
