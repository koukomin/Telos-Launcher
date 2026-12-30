package de.mm20.launcher2.ui.camera

import android.hardware.display.DisplayManager
import android.view.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints

// INVARIANT: the portrait bottom follows the physical edge, including reverse landscape.
internal fun cameraEdgeDegrees(landscape: Boolean, rotation: Int): Int = when {
    !landscape -> 0
    rotation == Surface.ROTATION_270 || rotation == Surface.ROTATION_180 -> 90
    else -> -90
}

@Composable
internal fun cameraEdgeRotation(landscape: Boolean): Int {
    val view = LocalView.current
    var rotation by remember(view) { mutableIntStateOf(view.display?.rotation ?: 0) }
    DisposableEffect(view) {
        val manager = view.context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) {
                val display = view.display ?: return
                if (display.displayId == id) rotation = display.rotation
            }
        }
        manager.registerDisplayListener(listener, view.handler)
        rotation = view.display?.rotation ?: 0
        onDispose { manager.unregisterDisplayListener(listener) }
    }
    return cameraEdgeDegrees(landscape, rotation)
}

// Rotate only the camera chrome. The preview, metering coordinates and tool panel stay upright.
internal fun Modifier.cameraEdge(degrees: Int) = layout { measurable, bounds ->
    val turned = degrees != 0
    val child = measurable.measure(if (!turned) bounds else Constraints(
        minWidth = bounds.minHeight, maxWidth = bounds.maxHeight,
        minHeight = bounds.minWidth, maxHeight = bounds.maxWidth,
    ))
    val width = if (turned) child.height else child.width
    val height = if (turned) child.width else child.height
    layout(width, height) {
        child.placeWithLayer((width - child.width) / 2, (height - child.height) / 2) {
            rotationZ = degrees.toFloat()
        }
    }
}
