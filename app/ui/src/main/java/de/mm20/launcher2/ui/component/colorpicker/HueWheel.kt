package de.mm20.launcher2.ui.component.colorpicker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.atan2

@Composable
internal fun HueWheel(
    hue: Float,
    color: Color,
    gradient: Brush,
    onHueChanged: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val updateHue by rememberUpdatedState(onHueChanged)
    BoxWithConstraints(
        modifier = modifier.padding(horizontal = 32.dp).aspectRatio(1f)
    ) {
        val width = maxWidth
        val height = maxHeight
        fun Density.selectHue(position: Offset) {
            val angle = atan2(
                position.y.toDouble() - height.toPx() / 2,
                position.x.toDouble() - width.toPx() / 2,
            )
            updateHue(((Math.toDegrees(angle) + 360f) % 360f).toFloat())
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(width, height) {
                    detectDragGestures { change, _ -> selectHue(change.position) }
                }
                .pointerInput(width, height) {
                    detectTapGestures { selectHue(it) }
                }
                .padding(8.dp)
        ) {
            drawCircle(
                brush = gradient,
                style = Stroke(20.dp.toPx())
            )
            drawCircle(
                color = color,
                style = Fill,
                center = center,
                radius = size.minDimension / 2 - 18.dp.toPx()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .rotate(hue),
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .shadow(1.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
                    .align(AbsoluteAlignment.CenterRight)
            )
        }
    }
}
