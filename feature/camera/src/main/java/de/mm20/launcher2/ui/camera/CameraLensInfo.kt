package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.relativeZoom

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build

// Logical zoom requests leave sensor handoff to Android and the camera HAL.
internal fun physicalZoomStops(context: Context, id: String): List<Float> {
    if (Build.VERSION.SDK_INT < 28) return emptyList()
    return runCatching {
        val manager = context.getSystemService(CameraManager::class.java) ?: return emptyList()
        val logical = manager.getCameraCharacteristics(id)
        val focal = CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS
        val dimensions = CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE
        val reference = logical[focal]?.firstOrNull() ?: return emptyList()
        val width = logical[dimensions]?.width ?: return emptyList()
        logical.physicalCameraIds.mapNotNull { physical ->
            runCatching {
                val sensor = manager.getCameraCharacteristics(physical)
                relativeZoom(sensor[focal]?.firstOrNull() ?: return@mapNotNull null,
                    sensor[dimensions]?.width ?: return@mapNotNull null, reference, width)
            }.getOrNull()
        }
    }.getOrDefault(emptyList())
}
