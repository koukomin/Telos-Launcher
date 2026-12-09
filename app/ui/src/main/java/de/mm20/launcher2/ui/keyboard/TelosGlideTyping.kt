package de.mm20.launcher2.ui.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

object TelosGlideTyping {
    val currentPathPoints = mutableStateListOf<Offset>()

    fun startSwipe() {
        currentPathPoints.clear()
    }

    fun addPoint(point: Offset) {
        currentPathPoints.add(point)
    }

    fun finishSwipe(
        lang: KeyboardLanguage,
        keys: List<KeyboardHitKey> = TelosKeyboardHits.snapshot(),
        privateMode: Boolean = false,
        onWordRecognized: (String) -> Unit,
    ) {
        if (currentPathPoints.size < 5) {
            currentPathPoints.clear()
            return
        }

        val word = TelosKeyboardSwipe.recognize(currentPathPoints.toList(), keys, lang, privateMode)
        currentPathPoints.clear()
        if (!word.isNullOrBlank()) onWordRecognized(word)
    }
}

@Composable
fun GlideTypingCanvas(
    lang: KeyboardLanguage,
    onWordRecognized: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val pathColor = TelosKeyboardAppearance.accent

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(lang) {
                detectDragGestures(
                    onDragStart = { offset ->
                        TelosGlideTyping.startSwipe()
                        TelosGlideTyping.addPoint(offset)
                    },
                    onDrag = { change, _ ->
                        runCatching { change.consume() }
                        TelosGlideTyping.addPoint(change.position)
                    },
                    onDragEnd = {
                        TelosGlideTyping.finishSwipe(lang, onWordRecognized = onWordRecognized)
                    },
                    onDragCancel = {
                        TelosGlideTyping.currentPathPoints.clear()
                    }
                )
            }
    ) {
        // Use toList() snapshot to avoid ConcurrentModificationException during rendering
        val points = runCatching { TelosGlideTyping.currentPathPoints.toList() }.getOrDefault(emptyList())
        if (points.size >= 2) {
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    lineTo(points[i].x, points[i].y)
                }
            }
            drawPath(
                path = path,
                color = pathColor,
                style = Stroke(
                    width = 8.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}
