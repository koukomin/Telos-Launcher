package de.mm20.launcher2.ui.component.colorpicker

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import kotlin.math.atan2

internal fun Modifier.hueGestures(
    width: Dp,
    height: Dp,
    onHueChanged: (Float) -> Unit,
): Modifier = this
    .pointerInput(Unit) {
        detectDragGestures { change, _ ->
            onHueChanged(hueAt(change.position, width.toPx(), height.toPx()))
        }
    }
    .pointerInput(Unit) {
        detectTapGestures { position ->
            onHueChanged(hueAt(position, width.toPx(), height.toPx()))
        }
    }

// The sweep starts at the right edge; screen Y increases clockwise from there.
private fun hueAt(position: Offset, width: Float, height: Float): Float {
    val angle = atan2(position.y.toDouble() - height / 2, position.x.toDouble() - width / 2)
    return ((Math.toDegrees(angle) + 360f) % 360f).toFloat()
}
