package de.mm20.launcher2.ui.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

object TelosGlideTyping {
    val currentPathPoints = mutableStateListOf<Offset>()

    // A long glide must not grow the trail (and recomposition) without bound.
    private const val MAX_POINTS = 256
    private const val MIN_POINT_DISTANCE_PX = 4f

    fun startSwipe() {
        currentPathPoints.clear()
    }

    fun addPoint(point: Offset) {
        if (!TelosKeyboardAppearance.glideEnabled) return
        val last = currentPathPoints.lastOrNull()
        if (last != null && (point - last).getDistance() < MIN_POINT_DISTANCE_PX) return
        if (currentPathPoints.size >= MAX_POINTS) currentPathPoints.removeAt(0)
        currentPathPoints.add(point)
    }

    /**
     * Points the trail overlay may draw: empty when glide or its trail
     * indicator is switched off. Overlays should read this, not the raw list.
     */
    fun trailPoints(): List<Offset> =
        if (TelosKeyboardAppearance.glideEnabled && TelosKeyboardAppearance.glideTrailEnabled) {
            currentPathPoints.toList()
        } else {
            emptyList()
        }

    fun finishSwipe(
        lang: KeyboardLanguage,
        keys: List<KeyboardHitKey> = TelosKeyboardHits.snapshot(),
        privateMode: Boolean = false,
        onWordRecognized: (String) -> Unit,
    ) {
        if (!TelosKeyboardAppearance.glideEnabled || currentPathPoints.size < 5) {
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
    modifier: Modifier = Modifier,
    privateMode: Boolean = false,
) {
    val glideEnabled = TelosKeyboardAppearance.glideEnabled
    val pathColor = TelosKeyboardAppearance.accent

    Canvas(
        modifier = modifier
            .fillMaxSize()
            // Decorative trail: keep it out of the accessibility tree.
            .clearAndSetSemantics { }
            .pointerInput(lang, glideEnabled, privateMode) {
                if (!glideEnabled) return@pointerInput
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
                        TelosGlideTyping.finishSwipe(
                            lang,
                            privateMode = privateMode,
                            onWordRecognized = onWordRecognized,
                        )
                    },
                    onDragCancel = {
                        TelosGlideTyping.currentPathPoints.clear()
                    }
                )
            }
    ) {
        // Snapshot to avoid ConcurrentModificationException during rendering.
        val points = runCatching { TelosGlideTyping.trailPoints() }.getOrDefault(emptyList())
        if (points.size >= 2) {
            // Fading, tapering trail like Gboard's glide indicator: older
            // segments are thinner and more transparent than the fingertip.
            val maxWidth = 8.dp.toPx()
            for (i in 1 until points.size) {
                val progress = i.toFloat() / points.lastIndex
                val segment = Path().apply {
                    moveTo(points[i - 1].x, points[i - 1].y)
                    lineTo(points[i].x, points[i].y)
                }
                drawPath(
                    path = segment,
                    color = pathColor.copy(alpha = 0.15f + 0.75f * progress),
                    style = Stroke(
                        width = maxWidth * (0.35f + 0.65f * progress),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}
