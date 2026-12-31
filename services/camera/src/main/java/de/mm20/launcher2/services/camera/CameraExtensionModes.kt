package de.mm20.launcher2.services.camera

import androidx.camera.extensions.ExtensionMode

/**
 * CameraX extension-mode constants behind a domain entry point, so camera
 * UI code does not import CameraX types (stage 3 of
 * docs/dev-notes/app-ui-split-plan.md). Values are the raw
 * [ExtensionMode] ints the capture engine already passes around.
 */
object CameraExtensionModes {
    const val BOKEH = ExtensionMode.BOKEH
    const val NIGHT = ExtensionMode.NIGHT
    const val HDR = ExtensionMode.HDR
}
