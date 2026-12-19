package de.mm20.launcher2.ui.media.photos

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import java.io.Serializable

// INVARIANT: final-frame fractions, independent of preview resolution, crop and export cap.
// Bound point storage because the edit session survives rotation via saved instance state.
internal data class PhotoMark(
    val points: FloatArray,
    val color: Int,
    val size: Float,
    val text: String?,
) : Serializable {
    fun draw(canvas: Canvas, width: Float, height: Float) {
        if (points.size < 2 || width <= 0f || height <= 0f) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color }
        val x = points[0] * width
        val y = points[1] * height
        val unit = minOf(width, height) * size
        if (text != null) {
            paint.textSize = unit
            val length = paint.measureText(text)
            if (length > width) paint.textSize *= width / length
            val half = (paint.measureText(text) / 2).coerceAtMost(width / 2)
            paint.textAlign = Paint.Align.CENTER
            val baseline = (y - (paint.ascent() + paint.descent()) / 2)
                .coerceIn(-paint.ascent(), height - paint.descent())
            canvas.drawText(text, x.coerceIn(half, width - half), baseline, paint)
        } else if (points.size < 4) {
            canvas.drawCircle(x, y, unit / 2, paint)
        } else {
            paint.strokeWidth = unit
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.style = Paint.Style.STROKE
            val path = Path()
            path.moveTo(x, y)
            var i = 2
            while (i + 1 < points.size) {
                path.lineTo(points[i] * width, points[i + 1] * height)
                i += 2
            }
            canvas.drawPath(path, paint)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PhotoMark) return false
        return points.contentEquals(other.points) &&
            color == other.color &&
            size == other.size &&
            text == other.text
    }

    override fun hashCode(): Int {
        var result = points.contentHashCode()
        result = 31 * result + color
        result = 31 * result + size.hashCode()
        result = 31 * result + (text?.hashCode() ?: 0)
        return result
    }
}

internal class MarkupTools {
    var tool by mutableIntStateOf(0)
    var color by mutableIntStateOf(android.graphics.Color.WHITE)
    var size by mutableFloatStateOf(0.5f)
    var text by mutableStateOf("")
    var emoji by mutableStateOf("❤️")
}

@Composable
internal fun MarkupControls(tools: MarkupTools, count: Int, onSelect: () -> Unit) {
    val labels = listOf(I18nR.string.screenshot_tool_draw, I18nR.string.pdft_watermark_text, I18nR.string.tag_icon_emoji)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            FilterChip(selected = tools.tool == i + 1, onClick = {
                onSelect()
                tools.tool = if (tools.tool == i + 1) 0 else i + 1
            }, label = { Text(stringResource(label)) })
        }
    }
    if (tools.tool == 0) return
    if (tools.tool == 2) {
        OutlinedTextField(value = tools.text, onValueChange = { if (it.length <= 100) tools.text = it },
            singleLine = true, label = { Text(stringResource(I18nR.string.pdft_watermark_text)) })
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (tools.tool == 3) {
            listOf("❤️", "⭐", "🔥", "🌈", "😎", "🥳", "🐰", "🌻", "✨", "🎉").forEach { icon ->
                FilterChip(selected = tools.emoji == icon, onClick = { tools.emoji = icon }, label = { Text(icon) })
            }
        } else {
            listOf(
                0xffffffff.toInt() to I18nR.string.wallpaper_content_white,
                0xff000000.toInt() to I18nR.string.wallpaper_content_black,
                0xffff4545.toInt() to I18nR.string.au3_commsfreeze_color_red,
                0xffffda44.toInt() to I18nR.string.vn_color_yellow,
                0xff39cf81.toInt() to I18nR.string.vn_color_green,
                0xff378afa.toInt() to I18nR.string.au3_commsfreeze_color_blue,
            ).forEach { (ink, label) ->
                val name = stringResource(label)
                FilterChip(selected = tools.color == ink, onClick = { tools.color = ink },
                    modifier = Modifier.semantics { contentDescription = name },
                    label = { Text("●", color = Color(ink)) })
            }
        }
    }
    val sizeLabel = stringResource(I18nR.string.pdft_size)
    Text("$sizeLabel · $count/96", style = MaterialTheme.typography.labelMedium)
    Slider(tools.size, { tools.size = it }, modifier = Modifier.semantics { contentDescription = sizeLabel })
}

@Composable
internal fun MarkupLayer(aspect: Float, marks: List<PhotoMark>, tools: MarkupTools, append: (PhotoMark) -> Unit) {
    var draft by remember { mutableStateOf<PhotoMark?>(null) }
    val commit by rememberUpdatedState(append)
    val tool = tools.tool
    val enabled = tool != 0 && marks.size < 96
    val input = if (!enabled) Modifier else Modifier.pointerInput(tool, aspect, marks.size) {
        try {
            awaitEachGesture {
                val down = awaitFirstDown()
                val label = when (tool) {
                    2 -> tools.text.trim().takeIf { it.isNotEmpty() } ?: return@awaitEachGesture
                    3 -> tools.emoji
                    else -> null
                }
                val thickness = if (label == null) 0.004f + tools.size * 0.05f else 0.04f + tools.size * 0.24f
                val points = ArrayList<Float>()
                fun sample(position: Offset) {
                    if (size.width <= 0 || size.height <= 0) return
                    if (label != null) points.clear()
                    if (points.size >= 512) {
                        // Decimate long strokes instead of cutting off the tail.
                        val retained = points.chunked(4).flatMap { it.take(2) }
                        points.clear()
                        points.addAll(retained)
                    }
                    points.add((position.x / size.width).coerceIn(0f, 1f))
                    points.add((position.y / size.height).coerceIn(0f, 1f))
                    draft = PhotoMark(points.toFloatArray(), tools.color, thickness, label)
                }
                down.consume()
                sample(down.position)
                val finished = drag(down.id) { change -> change.consume(); sample(change.position) }
                if (finished) draft?.let(commit)
                draft = null
            }
        } finally { draft = null }
    }
    androidx.compose.foundation.Canvas(Modifier.aspectRatio(aspect).clipToBounds().then(input)) {
        val canvas = drawContext.canvas.nativeCanvas
        marks.forEach { it.draw(canvas, size.width, size.height) }
        draft?.draw(canvas, size.width, size.height)
    }
}
