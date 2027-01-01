package de.mm20.launcher2.ui.camera

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import de.mm20.launcher2.services.speech.ScanPage
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.services.speech.validScanQuad

@Composable
internal fun ScanCornerEditor(bitmap: Bitmap, page: ScanPage, onApply: (List<Float>) -> Unit) {
    val x = page.cropX
    val y = page.cropY
    val initial = page.corners.ifEmpty { listOf(x, y, 1f - x, y, 1f - x, 1f - y, x, 1f - y) }
    var points by remember(page.id, initial) { mutableStateOf(initial) }
    val apply by rememberUpdatedState(onApply)
    val accent = telosAccentFor(0)
    Box(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height)) {
        Image(bitmap.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.matchParentSize().pointerInput(page.id) {
            var corner = 0
            detectDragGestures(
                onDragStart = { start ->
                    corner = (0..3).minBy { i ->
                        (Offset(points[i * 2] * size.width, points[i * 2 + 1] * size.height) - start).getDistance()
                    }
                },
                onDragEnd = { apply(points) },
            ) { change, delta ->
                change.consume()
                val moved = points.toMutableList()
                moved[corner * 2] = (moved[corner * 2] + delta.x / size.width).coerceIn(0f, 1f)
                moved[corner * 2 + 1] = (moved[corner * 2 + 1] + delta.y / size.height).coerceIn(0f, 1f)
                if (validScanQuad(moved)) points = moved
            }
        }) {
            fun corner(index: Int) = Offset(points[index * 2] * size.width, points[index * 2 + 1] * size.height)
            for (i in 0..3) {
                drawLine(accent, corner(i), corner((i + 1) % 4), strokeWidth = 2f)
                drawCircle(Color.Black, 10f, corner(i))
                drawCircle(accent, 7f, corner(i))
            }
        }
    }
}
