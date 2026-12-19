package de.mm20.launcher2.ui.media.photos
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.ui.res.stringResource
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect as CanvasRect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.common.completeImageExport
import de.mm20.launcher2.ui.component.rememberVirtualAppBlur
import de.mm20.launcher2.ui.base.ProvideCompositionLocals
import de.mm20.launcher2.ui.theme.LauncherTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/** Non destructive photo editor: the result is always saved as a new file. */
class PhotoEditorActivity : BaseActivity() {
    override fun onStart() {
        super.onStart()
        de.mm20.launcher2.base.VirtualAppGuard.enter(this, "telos_photos_app://photos")
    }

    override fun onStop() {
        de.mm20.launcher2.base.VirtualAppGuard.leave(this, "telos_photos_app://photos")
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data ?: run { finish(); return }
        setContent {
            ProvideCompositionLocals {
                LauncherTheme {
                    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                        PhotoEditor(uri, onClose = { finish() })
                    }
                }
            }
        }
    }
}

internal class Adjust(
    val rotation: Int,
    val flipH: Boolean,
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val filter: Int,
    val aspect: Float?,
    val left: Float = 0f, val right: Float = 1f,
    val top: Float = 0f, val bottom: Float = 1f,
    val marks: List<PhotoMark> = emptyList(),
    val perspectiveX: Float = 0f,
    val perspectiveY: Float = 0f,
)

private val aspects = listOf<Pair<String?, Float?>>(null to null, "1:1" to 1f, "4:3" to 4f / 3f, "3:4" to 3f / 4f, "16:9" to 16f / 9f, "9:16" to 9f / 16f)

private fun matrixFor(a: Adjust): ColorMatrix {
    val m = ColorMatrix()
    val sat = ColorMatrix().apply { setSaturation(a.saturation) }
    m.postConcat(sat)
    val c = a.contrast
    val t = (1f - c) * 127.5f + a.brightness
    m.postConcat(ColorMatrix(floatArrayOf(
        c, 0f, 0f, 0f, t,
        0f, c, 0f, 0f, t,
        0f, 0f, c, 0f, t,
        0f, 0f, 0f, 1f, 0f,
    )))
    m.postConcat(photoFilterMatrix(a.filter))
    return m
}

internal fun render(source: Bitmap, a: Adjust, maxOutputSide: Int = 0): Bitmap {
    val matrix = Matrix().apply {
        postRotate(a.rotation.toFloat())
        if (a.flipH) postScale(-1f, 1f)
    }
    val transformed = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    var x = (transformed.width * a.left).toInt().coerceIn(0, transformed.width - 1)
    var y = (transformed.height * a.top).toInt().coerceIn(0, transformed.height - 1)
    var w = ((transformed.width * a.right).toInt().coerceIn(x + 1, transformed.width) - x)
    var h = ((transformed.height * a.bottom).toInt().coerceIn(y + 1, transformed.height) - y)
    a.aspect?.let { ratio ->
        if (w.toFloat() / h > ratio) { val next = (h * ratio).toInt().coerceAtLeast(1); x += (w - next) / 2; w = next }
        else { val next = (w / ratio).toInt().coerceAtLeast(1); y += (h - next) / 2; h = next }
    }
    try {
        val (outputWidth, outputHeight) = editedPhotoDimensions(w, h, maxOutputSide)
        val out = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(matrixFor(a))
        }
        Canvas(out).apply {
            if (a.perspectiveX != 0f || a.perspectiveY != 0f) {
                // Sample an inscribed quadrilateral so no empty corners enter the exported frame.
                val dx = a.perspectiveX.coerceIn(-.3f, .3f) * h
                val dy = a.perspectiveY.coerceIn(-.3f, .3f) * w
                val l = x.toFloat()
                val t = y.toFloat()
                val r = l + w
                val b = t + h
                val topInset = dy.coerceAtLeast(0f)
                val bottomInset = (-dy).coerceAtLeast(0f)
                val leftInset = dx.coerceAtLeast(0f)
                val rightInset = (-dx).coerceAtLeast(0f)
                val corners = floatArrayOf(
                    l + topInset, t + leftInset, r - topInset, t + rightInset,
                    r - bottomInset, b - rightInset, l + bottomInset, b - leftInset,
                )
                val ow = outputWidth.toFloat()
                val oh = outputHeight.toFloat()
                val target = floatArrayOf(0f, 0f, ow, 0f, ow, oh, 0f, oh)
                val projection = Matrix()
                if (projection.setPolyToPoly(corners, 0, target, 0, 4)) {
                    drawBitmap(transformed, projection, paint)
                } else {
                    drawBitmap(transformed, Rect(x, y, x + w, y + h), Rect(0, 0, outputWidth, outputHeight), paint)
                }
            } else if (outputWidth == w && outputHeight == h) {
                drawBitmap(transformed, -x.toFloat(), -y.toFloat(), paint)
            } else {
                drawBitmap(transformed, Rect(x, y, x + w, y + h), Rect(0, 0, outputWidth, outputHeight), paint)
            }
            a.marks.forEach { it.draw(this, outputWidth.toFloat(), outputHeight.toFloat()) }
        }
        return out
    } finally {
        if (transformed !== source) transformed.recycle()
    }
}

internal fun editedPhotoDimensions(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
    val longSide = maxOf(width, height)
    if (maxSide <= 0 || longSide <= maxSide) return width to height
    val scale = maxSide.toDouble() / longSide
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}

private fun decode(context: android.content.Context, uri: Uri, maxSide: Int): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    val bmp = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val oriented = PhotoExif.applyOrientation(context, uri, bmp)
    if (oriented !== bmp) bmp.recycle()
    return oriented
}

/**
 * Renders the full size result. A photo of 50+ megapixels needs several bitmaps of its size at once, so on
 * OutOfMemoryError it is tried again from a smaller decode instead of ending the app.
 */
private suspend fun renderAndSave(
    context: android.content.Context, uri: Uri, a: Adjust, png: Boolean, jpegQuality: Int, maxOutputSide: Int,
): Uri? {
    for (maxSide in intArrayOf(6000, 4096, 2560)) {
        try {
            val full = decode(context, uri, maxSide) ?: return null
            val result = try { render(full, a, maxOutputSide) } finally { full.recycle() }
            try {
                return save(context, result, png, jpegQuality)
            } finally {
                result.recycle()
            }
        } catch (e: OutOfMemoryError) {
            System.gc()
        }
    }
    return null
}

private suspend fun save(context: android.content.Context, bitmap: Bitmap, png: Boolean, jpegQuality: Int): Uri? {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "Telos_${System.currentTimeMillis()}.${if (png) "png" else "jpg"}")
        put(MediaStore.Images.Media.MIME_TYPE, if (png) "image/png" else "image/jpeg")
        if (Build.VERSION.SDK_INT >= 29) {
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Telos")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val jobContext = coroutineContext
    jobContext.ensureActive()
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    val saved = completeImageExport(
        encode = {
            resolver.openOutputStream(uri)?.use { output ->
                encodeEditedPhoto(png, jpegQuality) { format, quality -> bitmap.compress(format, quality, output) }
            } == true
        },
        publish = {
            jobContext.ensureActive()
            Build.VERSION.SDK_INT < 29 || resolver.update(uri, ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }, null, null) > 0
        },
        discard = { resolver.delete(uri, null, null) },
    )
    return uri.takeIf { saved }
}

/** PNG ignores quality; keep its encoder value fixed while constraining JPEG to the slider range. */
internal fun encodeEditedPhoto(png: Boolean, jpegQuality: Int, encode: (Bitmap.CompressFormat, Int) -> Boolean): Boolean =
    encode(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (png) 100 else jpegQuality.coerceIn(1, 100))

@Composable
private fun PhotoEditor(uri: Uri, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        source = withContext(Dispatchers.IO) { runCatching { decode(context, uri, 2048) }.getOrNull() }
        loadFailed = source == null
    }

    var rotation by rememberSaveable { mutableIntStateOf(0) }
    var flipH by rememberSaveable { mutableStateOf(false) }
    var brightness by rememberSaveable { mutableFloatStateOf(0f) }
    var contrast by rememberSaveable { mutableFloatStateOf(1f) }
    var saturation by rememberSaveable { mutableFloatStateOf(1f) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var aspectIndex by rememberSaveable { mutableIntStateOf(0) }
    var left by rememberSaveable { mutableFloatStateOf(0f) }
    var right by rememberSaveable { mutableFloatStateOf(1f) }
    var top by rememberSaveable { mutableFloatStateOf(0f) }
    var bottom by rememberSaveable { mutableFloatStateOf(1f) }
    var perspectiveX by rememberSaveable { mutableFloatStateOf(0f) }
    var perspectiveY by rememberSaveable { mutableFloatStateOf(0f) }
    var compare by rememberSaveable { mutableStateOf(false) }
    var undo by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var redo by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var dragging by remember { mutableStateOf(false) }
    val tools = remember { MarkupTools() }
    var marks by rememberSaveable { mutableStateOf(arrayListOf<PhotoMark>()) }
    var markCount by rememberSaveable { mutableIntStateOf(0) }

    fun snapshot() = org.json.JSONArray().put(rotation).put(flipH).put(brightness.toDouble()).put(contrast.toDouble())
        .put(saturation.toDouble()).put(filter).put(aspectIndex).put(left.toDouble()).put(right.toDouble())
        .put(top.toDouble()).put(bottom.toDouble()).put(markCount)
        .put(perspectiveX.toDouble()).put(perspectiveY.toDouble()).toString()
    fun record() { undo = ArrayList((undo + snapshot()).takeLast(30)); redo = arrayListOf() }
    fun beginDrag() { if (!dragging) { record(); dragging = true } }
    fun restore(snapshot: String) {
        val values = org.json.JSONArray(snapshot)
        markCount = values.optInt(11).coerceIn(0, marks.size)
        perspectiveX = values.optDouble(12, 0.0).toFloat()
        perspectiveY = values.optDouble(13, 0.0).toFloat()
        rotation = values.getInt(0); flipH = values.getBoolean(1)
        brightness = values.getDouble(2).toFloat(); contrast = values.getDouble(3).toFloat(); saturation = values.getDouble(4).toFloat()
        filter = values.getInt(5); aspectIndex = values.getInt(6)
        left = values.getDouble(7).toFloat(); right = values.getDouble(8).toFloat()
        top = values.getDouble(9).toFloat(); bottom = values.getDouble(10).toFloat()
    }
    var png by rememberSaveable { mutableStateOf(false) }
    var jpegQuality by rememberSaveable { mutableIntStateOf(95) }
    var maxOutputSide by rememberSaveable { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var showExport by rememberSaveable { mutableStateOf(false) }
    var pane by rememberSaveable { mutableStateOf<EditorPane?>(null) }
    val blur = rememberVirtualAppBlur()

    fun adjust() = Adjust(rotation, flipH, brightness, contrast, saturation, filter, aspects[aspectIndex].second, left, right, top, bottom, marks.take(markCount), perspectiveX, perspectiveY)
    val bmp = source

    fun saveCopy() {
        showExport = false
        saving = true
        val a = adjust()
        val savePng = png
        val saveQuality = jpegQuality
        val saveMaxSide = maxOutputSide
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    renderAndSave(context, uri, a, savePng, saveQuality, saveMaxSide)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            saving = false
            Toast.makeText(context, context.getString(if (saved != null) I18nR.string.au_viewer_saved_to_telos else I18nR.string.au_viewer_save_failed), Toast.LENGTH_SHORT).show()
            if (saved != null) onClose()
        }
    }

    if (showExport) AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = { showExport = false },
        title = { Text(stringResource(I18nR.string.au_viewer_save_copy)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PhotoExportOptions(png, { png = it }, jpegQuality, { jpegQuality = it },
                    maxOutputSide, { maxOutputSide = it })
            }
        },
        confirmButton = {
            Button(enabled = bmp != null && !saving, onClick = ::saveCopy) {
                Text(stringResource(I18nR.string.au_viewer_save_copy))
            }
        },
        dismissButton = {
            TextButton(onClick = { showExport = false }) { Text(stringResource(I18nR.string.hc_cancel)) }
        },
    )

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
        val toolPanelHeight = minOf(260.dp, maxHeight * .32f)
        Column(Modifier.fillMaxSize()) {
            ViewerTopChrome(blur) {
                TextButton(onClick = onClose) { Text(stringResource(I18nR.string.hc_cancel)) }
                Spacer(Modifier.weight(1f))
                Button(enabled = bmp != null && !saving, onClick = { showExport = true }) {
                    Text(stringResource(if (saving) I18nR.string.au_viewer_saving else I18nR.string.au_viewer_save_copy))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
                if (bmp != null) {
                    val a = adjust()
                    val showCropFrame = pane == EditorPane.Crop && a.aspect == null && !compare
                    val preview = if (showCropFrame) {
                        remember(bmp, rotation, flipH) { render(bmp, Adjust(rotation, flipH, 0f, 1f, 1f, 0, null)) }
                    } else {
                        remember(bmp, rotation, flipH, aspectIndex, left, right, top, bottom, perspectiveX, perspectiveY) {
                            render(bmp, Adjust(rotation, flipH, 0f, 1f, 1f, 0, a.aspect, left, right, top, bottom,
                                perspectiveX = perspectiveX, perspectiveY = perspectiveY))
                        }
                    }
                    Image(
                        bitmap = (if (compare) bmp else preview).asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = if (compare) null else ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(matrixFor(a).array)),
                        modifier = Modifier.fillMaxSize().graphicsLayer(),
                    )
                    if (showCropFrame) {
                        PhotoCropHandles(
                            aspect = preview.width.toFloat() / preview.height,
                            frame = CanvasRect(left, top, right, bottom),
                            onDrag = { frame ->
                                beginDrag()
                                left = frame.left; top = frame.top
                                right = frame.right; bottom = frame.bottom
                            },
                            onDragFinished = { dragging = false },
                        )
                    } else if (!compare) {
                        MarkupLayer(preview.width.toFloat() / preview.height, a.marks, tools) { mark ->
                            record()
                            marks = ArrayList(marks.take(markCount) + mark)
                            markCount = marks.size
                        }
                    }
                } else if (loadFailed) {
                    Text(stringResource(I18nR.string.au_files_cannot_open_picture), Modifier.padding(16.dp))
                } else CircularProgressIndicator()
            }
            if (pane != null) key(pane) {
                Column(Modifier.fillMaxWidth().heightIn(max = toolPanelHeight)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    when (pane) {
                        EditorPane.Crop -> {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip(onClick = { record(); rotation = (rotation + 270) % 360 }, label = { Text(stringResource(I18nR.string.hc_rotate_left)) })
                                AssistChip(onClick = { record(); rotation = (rotation + 90) % 360 }, label = { Text(stringResource(I18nR.string.hc_rotate_right)) })
                                AssistChip(onClick = { record(); flipH = !flipH }, label = { Text(stringResource(I18nR.string.hc_flip)) })
                            }
                            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(aspects.size) { i ->
                                    FilterChip(selected = aspectIndex == i, onClick = { if (aspectIndex != i) { record(); aspectIndex = i } }, label = { Text(aspects[i].first ?: stringResource(I18nR.string.au_viewer_aspect_free)) })
                                }
                            }
                            Text(stringResource(I18nR.string.camera_scan_crop_width), style = MaterialTheme.typography.labelMedium)
                            RangeSlider(value = left..right, onValueChange = { beginDrag(); left = it.start.coerceIn(0f, 0.99f); right = it.endInclusive.coerceIn(left + 0.01f, 1f) }, onValueChangeFinished = { dragging = false })
                            Text(stringResource(I18nR.string.camera_scan_crop_height), style = MaterialTheme.typography.labelMedium)
                            RangeSlider(value = top..bottom, onValueChange = { beginDrag(); top = it.start.coerceIn(0f, 0.99f); bottom = it.endInclusive.coerceIn(top + 0.01f, 1f) }, onValueChangeFinished = { dragging = false })
                        }
                        EditorPane.Perspective -> {
                            val perspective = stringResource(I18nR.string.viewer_perspective)
                            Text(perspective, style = MaterialTheme.typography.labelMedium)
                            for (axis in listOf("X", "Y")) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(axis)
                                    Slider(value = if (axis == "X") perspectiveX else perspectiveY,
                                        onValueChange = {
                                            beginDrag()
                                            compare = false
                                            if (axis == "X") perspectiveX = it else perspectiveY = it
                                        }, onValueChangeFinished = { dragging = false },
                                        valueRange = -.3f.. .3f, steps = 59,
                                        modifier = Modifier.weight(1f).semantics { contentDescription = "$perspective $axis" })
                                }
                            }
                        }
                        EditorPane.Color -> {
                            Text(stringResource(I18nR.string.hc_brightness), style = MaterialTheme.typography.labelMedium)
                            Slider(value = brightness, onValueChange = { beginDrag(); brightness = it }, onValueChangeFinished = { dragging = false }, valueRange = -100f..100f)
                            Text(stringResource(I18nR.string.hc_contrast), style = MaterialTheme.typography.labelMedium)
                            Slider(value = contrast, onValueChange = { beginDrag(); contrast = it }, onValueChangeFinished = { dragging = false }, valueRange = 0.5f..1.8f)
                            Text(stringResource(I18nR.string.hc_saturation), style = MaterialTheme.typography.labelMedium)
                            Slider(value = saturation, onValueChange = { beginDrag(); saturation = it }, onValueChangeFinished = { dragging = false }, valueRange = 0f..2f)
                        }
                        EditorPane.Filters -> {
                            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(photoFilterLabels.size) { i ->
                                    FilterChip(selected = filter == i, onClick = { if (filter != i) { record(); filter = i } }, label = { Text(stringResource(photoFilterLabels[i])) })
                                }
                            }
                        }
                        EditorPane.Markup -> MarkupControls(tools, markCount) { compare = false }
                        null -> Unit
                    }
                }
            }
            ViewerPillBar(blur, photoBackdrop = uri) {
                EditorPane.entries.forEach { tool ->
                    FilterChip(selected = pane == tool, onClick = {
                        val next = if (pane == tool) null else tool
                        if (next != EditorPane.Markup) tools.tool = 0
                        dragging = false
                        pane = next
                    }, label = { Text(stringResource(tool.label)) })
                    Spacer(Modifier.width(6.dp))
                }
                AssistChip(enabled = undo.isNotEmpty(), onClick = {
                    photoHistoryMove(undo, redo, snapshot())?.let { move ->
                        restore(move.snapshot); undo = move.remaining; redo = move.opposite
                    }
                }, label = { Text(stringResource(I18nR.string.action_undo)) })
                AssistChip(enabled = redo.isNotEmpty(), onClick = {
                    photoHistoryMove(redo, undo, snapshot())?.let { move ->
                        restore(move.snapshot); redo = move.remaining; undo = move.opposite
                    }
                }, label = { Text(stringResource(I18nR.string.viewer_redo)) })
                FilterChip(selected = compare, onClick = { compare = !compare }, label = { Text(stringResource(I18nR.string.pdft_compare_original)) })
            }
        }
    }
}

private enum class EditorPane(val label: Int) {
    Crop(I18nR.string.screenshot_tool_crop),
    Perspective(I18nR.string.viewer_perspective),
    Color(I18nR.string.pdft_color),
    Filters(I18nR.string.telos_store_filters),
    Markup(I18nR.string.screenshot_tool_draw),
}

@Composable
private fun PhotoExportOptions(
    png: Boolean,
    onPng: (Boolean) -> Unit,
    jpegQuality: Int,
    onQuality: (Int) -> Unit,
    maxOutputSide: Int,
    onMaxSide: (Int) -> Unit,
) {
    Text(stringResource(I18nR.string.camera_format), style = MaterialTheme.typography.labelMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !png, onClick = { onPng(false) }, label = { Text("JPEG") })
        FilterChip(selected = png, onClick = { onPng(true) }, label = { Text("PNG") })
    }
    if (!png) {
        val qualityLabel = stringResource(I18nR.string.pdft_quality)
        Text("$qualityLabel: $jpegQuality%", style = MaterialTheme.typography.labelMedium)
        Slider(value = jpegQuality.toFloat(), onValueChange = { onQuality(it.roundToInt()) },
            valueRange = 1f..100f, modifier = Modifier.semantics { contentDescription = qualityLabel })
    }
    Text(stringResource(I18nR.string.screenrec_resolution), style = MaterialTheme.typography.labelMedium)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (limit in listOf(0, 1080, 2048, 4096)) {
            FilterChip(
                selected = maxOutputSide == limit,
                onClick = { onMaxSide(limit) },
                label = { Text(if (limit == 0) stringResource(I18nR.string.dl_m_container_auto) else "$limit px") },
            )
        }
    }
}
