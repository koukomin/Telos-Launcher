package de.mm20.launcher2.ui.media.photos

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

private const val MIN_CROP_SPAN = .01f

internal enum class PhotoCropCorner(val fromLeft: Boolean, val fromTop: Boolean) {
    TopLeft(true, true), TopRight(false, true), BottomLeft(true, false), BottomRight(false, false),
}

internal fun movePhotoCropCorner(frame: Rect, corner: PhotoCropCorner, delta: Offset): Rect =
    Rect(
        left = if (corner.fromLeft) (frame.left + delta.x).coerceIn(0f, (frame.right - MIN_CROP_SPAN).coerceAtLeast(0f)) else frame.left,
        top = if (corner.fromTop) (frame.top + delta.y).coerceIn(0f, (frame.bottom - MIN_CROP_SPAN).coerceAtLeast(0f)) else frame.top,
        right = if (!corner.fromLeft) (frame.right + delta.x).coerceIn((frame.left + MIN_CROP_SPAN).coerceAtMost(1f), 1f) else frame.right,
        bottom = if (!corner.fromTop) (frame.bottom + delta.y).coerceIn((frame.top + MIN_CROP_SPAN).coerceAtMost(1f), 1f) else frame.bottom,
    )

@Composable
internal fun PhotoCropHandles(
    aspect: Float,
    frame: Rect,
    onDrag: (Rect) -> Unit,
    onDragFinished: () -> Unit,
) {
    val currentFrame by rememberUpdatedState(frame)
    val update by rememberUpdatedState(onDrag)
    val finished by rememberUpdatedState(onDragFinished)
    Canvas(Modifier.aspectRatio(aspect).pointerInput(aspect) {
        var corner: PhotoCropCorner? = null
        var dragFrame = Rect.Zero
        val hitRadius = 24.dp.toPx()
        fun stopDrag() {
            if (corner != null) finished()
            corner = null
        }
        try {
            detectDragGestures(
                onDragStart = { down ->
                    dragFrame = currentFrame
                    val scale = Size(size.width.toFloat(), size.height.toFloat())
                    val pixels = dragFrame.toPixels(scale)
                    corner = PhotoCropCorner.entries.minBy { (pixels.corner(it) - down).getDistanceSquared() }
                        .takeIf { (pixels.corner(it) - down).getDistanceSquared() <= hitRadius * hitRadius }
                },
                onDragEnd = ::stopDrag,
                onDragCancel = ::stopDrag,
                onDrag = { change, offset ->
                    val handle = corner
                    if (handle != null && size.width > 0 && size.height > 0) {
                        change.consume()
                        val next = movePhotoCropCorner(
                            dragFrame, handle, Offset(offset.x / size.width, offset.y / size.height),
                        )
                        if (next != dragFrame) {
                            dragFrame = next
                            update(next)
                        }
                    }
                },
            )
        } finally {
            stopDrag()
        }
    }) {
        val crop = frame.toPixels(size)
        val shade = Color.Black.copy(alpha = .58f)
        drawRect(shade, size = Size(size.width, crop.top))
        drawRect(shade, topLeft = Offset(0f, crop.bottom), size = Size(size.width, size.height - crop.bottom))
        drawRect(shade, topLeft = Offset(0f, crop.top), size = Size(crop.left, crop.height))
        drawRect(shade, topLeft = Offset(crop.right, crop.top), size = Size(size.width - crop.right, crop.height))
        drawRect(Color.White.copy(alpha = .8f), topLeft = crop.topLeft, size = crop.size, style = Stroke(1.dp.toPx()))
        for (fraction in listOf(1f / 3f, 2f / 3f)) {
            val x = crop.left + fraction * crop.width
            val y = crop.top + fraction * crop.height
            val grid = Color.White.copy(alpha = .42f)
            drawLine(grid, Offset(x, crop.top), Offset(x, crop.bottom), strokeWidth = 1.dp.toPx())
            drawLine(grid, Offset(crop.left, y), Offset(crop.right, y), strokeWidth = 1.dp.toPx())
        }
        PhotoCropCorner.entries.forEach { handle ->
            val center = crop.corner(handle)
            drawCircle(Color.Black.copy(alpha = .8f), radius = 8.dp.toPx(), center = center)
            drawCircle(Color.White, radius = 6.dp.toPx(), center = center)
        }
    }
}

private fun Rect.corner(corner: PhotoCropCorner) =
    Offset(if (corner.fromLeft) left else right, if (corner.fromTop) top else bottom)

private fun Rect.toPixels(size: Size) =
    Rect(left * size.width, top * size.height, right * size.width, bottom * size.height)
