/*
 * Telos PDF tools.
 *
 * Adapted from PaperKnife+ (https://github.com/potatameister/PaperKnifePlus)
 * Copyright (C) potatameister and PaperKnife+ contributors
 * Copyright (C) 2026 Telos contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version. It is distributed WITHOUT ANY WARRANTY; see the
 * GNU General Public License for more details (https://www.gnu.org/licenses/).
 *
 * PDF processing uses PdfBox-Android (https://github.com/TomRoush/PdfBox-Android, Apache-2.0).
 */

package de.mm20.launcher2.ui.media.docs.pdf
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.min

private fun digitsOnly(s: String): String = s.filter { it.isDigit() }.take(6)

private val inkColors = listOf(0xFF000000.toInt(), 0xFF0D47A1.toInt(), 0xFF1B5E20.toInt())
private val markColors = listOf(0xFF000000.toInt(), 0xFF757575.toInt(), 0xFFD32F2F.toInt(), 0xFF1976D2.toInt(), 0xFF388E3C.toInt())

@Composable
private fun ColorRow(colors: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(0.dp), modifier = Modifier.padding(vertical = 0.dp)) {
        colors.forEach { c ->
            val isSelected = c == selected
            Box(Modifier.size(48.dp).clickable { onSelect(c) }, contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(36.dp)
                        .background(Color(c), CircleShape)
                        .border(
                            if (isSelected) 3.dp else 1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            CircleShape,
                        ),
                )
            }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, valueText: String) {
    Column {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(valueText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

// ---------------------------------------------------------------- watermark

@Composable
internal fun ColumnScope.WatermarkBody(vm: PdfToolsViewModel, src: PdfSource) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var useImage by remember { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var size by remember { mutableFloatStateOf(0.5f) }
    var opacity by remember { mutableFloatStateOf(0.3f) }
    var rotation by remember { mutableFloatStateOf(-45f) }
    var color by remember { mutableIntStateOf(markColors[1]) }
    var tiled by remember { mutableStateOf(false) }
    val pickImage = rememberSingleImagePicker { imageUri = it }
    val pages = rememberPdfPages(src.file)

    val mark by produceState<Bitmap?>(null, useImage, text, imageUri, color, opacity) {
        value = withContext(Dispatchers.IO) {
            if (useImage) imageUri?.let { PdfBitmaps.imageMark(context, it, opacity) }
            else if (text.isNotBlank()) PdfBitmaps.textBitmap(text.trim(), color, (opacity * 255).roundToInt(), 3f)
            else null
        }
    }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.height(220.dp).aspectRatio(0.707f).clip(MaterialTheme.shapes.small).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)) {
                if (pages != null) PdfThumb(pages, 0, Modifier.fillMaxSize(), widthPx = 400)
                val m = mark
                if (m != null) {
                    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Image(
                            m.asImageBitmap(), null,
                            Modifier.width(maxWidth * size).graphicsLayer { rotationZ = rotation },
                            contentScale = ContentScale.FillWidth,
                        )
                    }
                }
            }
        }
        ChoiceRow(
            listOf(false to stringResource(I18nR.string.pdft_watermark_text), true to stringResource(I18nR.string.pdft_watermark_image)),
            useImage,
        ) { useImage = it }
        if (useImage) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = pickImage) { Text(stringResource(I18nR.string.pdft_choose_image)) }
                if (imageUri != null) Text(stringResource(I18nR.string.pdft_image_chosen), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodySmall)
            }
        } else {
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(80) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text(stringResource(I18nR.string.pdft_watermark_text_label)) },
            )
            SectionLabel(stringResource(I18nR.string.pdft_color))
            ColorRow(markColors, color) { color = it }
        }
        LabeledSlider(stringResource(I18nR.string.pdft_size), size, 0.1f..1f, { size = it }, "${(size * 100).roundToInt()}%")
        LabeledSlider(stringResource(I18nR.string.pdft_opacity), opacity, 0.05f..1f, { opacity = it }, "${(opacity * 100).roundToInt()}%")
        LabeledSlider(stringResource(I18nR.string.pdft_rotation), rotation, -180f..180f, { rotation = it }, "${rotation.roundToInt()}°")
        SwitchRow(stringResource(I18nR.string.pdft_watermark_tiled), tiled) { tiled = it }
    }
    ActionBar(stringResource(I18nR.string.pdft_apply), mark != null, onClick = {
        val m = mark ?: return@ActionBar
        val s = size
        val r = rotation
        val t = tiled
        vm.run(PdfTool.WATERMARK, src.sizeBytes) { p -> PdfEngine.watermark(context.applicationContext, src, m, s, r, t, p) }
    })
}

// ---------------------------------------------------------------- page numbers

@Composable
internal fun ColumnScope.PageNumbersBody(vm: PdfToolsViewModel, src: PdfSource) {
    var format by rememberSaveable { mutableStateOf("{n}") }
    var position by rememberSaveable { mutableStateOf(NumberPosition.BOTTOM_CENTER) }
    var fontSize by remember { mutableFloatStateOf(12f) }
    var color by remember { mutableIntStateOf(markColors[0]) }
    var start by rememberSaveable { mutableStateOf("1") }
    var skip by rememberSaveable { mutableStateOf("0") }
    val startNumber = start.toIntOrNull() ?: 1
    val skipFirst = (skip.toIntOrNull() ?: 0).coerceIn(0, src.pageCount - 1)
    val sample = format.replace("{n}", startNumber.toString()).replace("{total}", (startNumber + src.pageCount - skipFirst - 1).toString())

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        SectionLabel(stringResource(I18nR.string.pdft_numbers_format))
        ChoiceRow(
            listOf("{n}" to "1", "{n} / {total}" to "1 / N", "- {n} -" to "- 1 -").map { it.first to it.second },
            format,
        ) { format = it }
        OutlinedTextField(
            value = format, onValueChange = { format = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            label = { Text(stringResource(I18nR.string.pdft_numbers_format_label)) },
            supportingText = { Text(stringResource(I18nR.string.pdft_numbers_format_hint)) },
        )
        Text(stringResource(I18nR.string.pdft_numbers_sample, sample), style = MaterialTheme.typography.bodyMedium)
        SectionLabel(stringResource(I18nR.string.pdft_position))
        ChoiceRow(
            listOf(
                NumberPosition.TOP_LEFT to stringResource(I18nR.string.pdft_pos_top_left),
                NumberPosition.TOP_CENTER to stringResource(I18nR.string.pdft_pos_top_center),
                NumberPosition.TOP_RIGHT to stringResource(I18nR.string.pdft_pos_top_right),
                NumberPosition.BOTTOM_LEFT to stringResource(I18nR.string.pdft_pos_bottom_left),
                NumberPosition.BOTTOM_CENTER to stringResource(I18nR.string.pdft_pos_bottom_center),
                NumberPosition.BOTTOM_RIGHT to stringResource(I18nR.string.pdft_pos_bottom_right),
            ),
            position,
        ) { position = it }
        LabeledSlider(stringResource(I18nR.string.pdft_size), fontSize, 8f..32f, { fontSize = it }, "${fontSize.roundToInt()}")
        SectionLabel(stringResource(I18nR.string.pdft_color))
        ColorRow(markColors, color) { color = it }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = start, onValueChange = { start = digitsOnly(it) }, singleLine = true,
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(I18nR.string.pdft_numbers_start)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                value = skip, onValueChange = { skip = digitsOnly(it) }, singleLine = true,
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(I18nR.string.pdft_numbers_skip)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
    }
    ActionBar(stringResource(I18nR.string.pdft_apply), format.isNotBlank() && start.isNotEmpty(), onClick = {
        val f = format
        val pos = position
        val fs = fontSize
        val c = color
        vm.run(PdfTool.PAGE_NUMBERS, src.sizeBytes) { p ->
            PdfEngine.pageNumbers(vm.context, src, f, pos, fs, c, startNumber, skipFirst, p)
        }
    })
}

// ---------------------------------------------------------------- sign

private class PlaceState {
    var x by mutableFloatStateOf(0.7f)
    var y by mutableFloatStateOf(0.85f)
    var w by mutableFloatStateOf(0.3f)
    var rot by mutableFloatStateOf(0f)
}

private enum class SignScope { THIS_PAGE, ALL_PAGES, LAST_PAGE }

@Composable
internal fun ColumnScope.SignBody(vm: PdfToolsViewModel, src: PdfSource) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var signature by remember { mutableStateOf<Bitmap?>(null) }
    var fromImage by remember { mutableStateOf(false) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var ink by remember { mutableIntStateOf(inkColors[1]) }
    var transparentBg by remember { mutableStateOf(true) }
    var rawImage by remember { mutableStateOf<Bitmap?>(null) }
    val density = LocalDensity.current
    val pickImage = rememberSingleImagePicker { uri ->
        scope.launch {
            rawImage = withContext(Dispatchers.IO) { PdfBitmaps.decodeImage(context, uri, 1200, keepAlpha = true) }
        }
    }
    val placement = remember { PlaceState() }
    var page by remember { mutableIntStateOf(0) }
    var signScope by remember { mutableStateOf(SignScope.THIS_PAGE) }
    val pages = rememberPdfPages(src.file)

    val sig = signature
    if (sig == null) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            ChoiceRow(
                listOf(false to stringResource(I18nR.string.pdft_sign_draw), true to stringResource(I18nR.string.pdft_sign_image)),
                fromImage,
            ) { fromImage = it }
            if (!fromImage) {
                Text(
                    stringResource(I18nR.string.pdft_sign_draw_hint),
                    Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SignaturePad(
                    strokes, Color(ink),
                    Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.medium)
                        .background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                        .onSizeChanged { padSize = it },
                )
                ColorRow(inkColors, ink) { ink = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }, enabled = strokes.isNotEmpty()) {
                        Text(stringResource(I18nR.string.pdft_undo))
                    }
                    OutlinedButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty()) { Text(stringResource(I18nR.string.pdft_clear)) }
                }
            } else {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = pickImage) { Text(stringResource(I18nR.string.pdft_choose_image)) }
                }
                SwitchRow(stringResource(I18nR.string.pdft_sign_remove_bg), transparentBg) { transparentBg = it }
                rawImage?.let { raw ->
                    Image(
                        raw.asImageBitmap(), null,
                        Modifier.fillMaxWidth().height(180.dp).padding(top = 8.dp).background(Color(0xFFE0E0E0)),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
        val ready = if (fromImage) rawImage != null else strokes.isNotEmpty()
        ActionBar(stringResource(I18nR.string.pdft_sign_use), ready, onClick = {
            scope.launch {
                signature = withContext(Dispatchers.IO) {
                    if (fromImage) rawImage?.let { if (transparentBg) whiteToTransparent(it) else it }
                    else strokesToBitmap(strokes.toList(), ink, with(density) { 3.dp.toPx() })
                }
            }
        })
    } else {
        Text(
            stringResource(I18nR.string.pdft_sign_place_hint),
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
            if (pages != null) PlacementEditor(pages, page, sig, placement, Modifier.fillMaxSize())
        }
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { page = (page - 1).coerceAtLeast(0) }, enabled = page > 0) {
                Ico(BaseR.drawable.arrow_back_24px, description = stringResource(I18nR.string.pdft_previous))
            }
            Text(stringResource(I18nR.string.pdft_page_of, page + 1, src.pageCount), style = MaterialTheme.typography.labelLarge)
            IconButton(onClick = { page = (page + 1).coerceAtMost(src.pageCount - 1) }, enabled = page < src.pageCount - 1) {
                Ico(BaseR.drawable.arrow_forward_24px, description = stringResource(I18nR.string.pdft_next))
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { signature = null }) { Text(stringResource(I18nR.string.pdft_sign_change)) }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            ChoiceRow(
                listOf(
                    SignScope.THIS_PAGE to stringResource(I18nR.string.pdft_sign_scope_this),
                    SignScope.ALL_PAGES to stringResource(I18nR.string.pdft_sign_scope_all),
                    SignScope.LAST_PAGE to stringResource(I18nR.string.pdft_sign_scope_last),
                ),
                signScope,
            ) { signScope = it }
            LabeledSlider(
                stringResource(I18nR.string.pdft_rotation), placement.rot, -180f..180f, { placement.rot = it },
                "${placement.rot.roundToInt()}°",
            )
        }
        ActionBar(stringResource(I18nR.string.pdft_apply), true, onClick = {
            val target = when (signScope) {
                SignScope.THIS_PAGE -> page
                SignScope.ALL_PAGES -> -1
                SignScope.LAST_PAGE -> src.pageCount - 1
            }
            val pl = Placement(target, placement.x, placement.y, placement.w, placement.rot, sig)
            vm.run(PdfTool.SIGN, src.sizeBytes) { p -> PdfEngine.sign(vm.context, src, listOf(pl), p) }
        })
    }
}

@Composable
private fun PlacementEditor(pages: PdfPages, page: Int, sig: Bitmap, st: PlaceState, modifier: Modifier) {
    val bmp by produceState<Bitmap?>(null, pages, page) {
        val fresh = withContext(Dispatchers.IO) { runCatching { pages.render(page, 1000) }.getOrNull() }
        if (fresh != null) value = fresh
    }
    val b = bmp
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        if (b != null) {
            val aspect = b.width.toFloat() / b.height
            val w = minOf(maxWidth, maxHeight * aspect)
            val h = w / aspect
            Box(
                Modifier
                    .size(w, h)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, rotation ->
                            st.x = (st.x + pan.x / size.width).coerceIn(0f, 1f)
                            st.y = (st.y + pan.y / size.height).coerceIn(0f, 1f)
                            st.w = (st.w * zoom).coerceIn(0.05f, 0.95f)
                            st.rot = ((st.rot + rotation + 540f) % 360f) - 180f
                        }
                    },
            ) {
                Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                val sw = w * st.w
                val sh = sw * sig.height / sig.width
                Image(
                    sig.asImageBitmap(), null,
                    Modifier
                        .offset { IntOffset((st.x * w.toPx() - sw.toPx() / 2).roundToInt(), (st.y * h.toPx() - sh.toPx() / 2).roundToInt()) }
                        .size(sw, sh)
                        .graphicsLayer { rotationZ = st.rot },
                    contentScale = ContentScale.FillBounds,
                )
            }
        }
    }
}

@Composable
private fun SignaturePad(strokes: SnapshotStateList<List<Offset>>, color: Color, modifier: Modifier) {
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    Canvas(
        modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { o -> current = listOf(o) },
                onDragEnd = {
                    if (current.isNotEmpty()) strokes.add(current)
                    current = emptyList()
                },
                onDragCancel = {
                    if (current.isNotEmpty()) strokes.add(current)
                    current = emptyList()
                },
            ) { change, _ ->
                change.consume()
                current = current + change.position
            }
        },
    ) {
        val width = 3.dp.toPx()
        (strokes.toList() + listOf(current)).forEach { pts ->
            if (pts.size == 1) {
                drawCircle(color, width / 2, pts[0])
            } else if (pts.size > 1) {
                val path = Path()
                path.moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) path.lineTo(pts[i].x, pts[i].y)
                drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

private fun strokesToBitmap(strokes: List<List<Offset>>, ink: Int, strokePx: Float): Bitmap? {
    val pts = strokes.flatten()
    if (pts.isEmpty()) return null
    val minX = pts.minOf { it.x }
    val maxX = pts.maxOf { it.x }
    val minY = pts.minOf { it.y }
    val maxY = pts.maxOf { it.y }
    val pad = strokePx * 2
    val bw = (maxX - minX) + 2 * pad
    val bh = (maxY - minY) + 2 * pad
    val scale = min(3f, 1200f / max(bw, 1f))
    val bmp = Bitmap.createBitmap((bw * scale).toInt().coerceAtLeast(1), (bh * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
        this.strokeWidth = strokePx * scale
        this.color = ink
    }
    val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = ink }
    for (s in strokes) {
        if (s.size == 1) {
            canvas.drawCircle((s[0].x - minX + pad) * scale, (s[0].y - minY + pad) * scale, strokePx * scale / 2, dot)
        } else if (s.size > 1) {
            val path = android.graphics.Path()
            path.moveTo((s[0].x - minX + pad) * scale, (s[0].y - minY + pad) * scale)
            for (i in 1 until s.size) path.lineTo((s[i].x - minX + pad) * scale, (s[i].y - minY + pad) * scale)
            canvas.drawPath(path, line)
        }
    }
    return bmp
}

/** Makes the light paper of a photographed signature transparent. */
private fun whiteToTransparent(src: Bitmap): Bitmap {
    val w = src.width
    val h = src.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val row = IntArray(w)
    for (y in 0 until h) {
        src.getPixels(row, 0, w, 0, y, w, 1)
        for (x in 0 until w) {
            val c = row[x]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val lum = (r * 3 + g * 6 + b) / 10
            val alpha = ((225 - lum) * 255 / 120).coerceIn(0, 255) * ((c ushr 24) and 0xFF) / 255
            row[x] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
        }
        out.setPixels(row, 0, w, 0, y, w, 1)
    }
    return out
}

