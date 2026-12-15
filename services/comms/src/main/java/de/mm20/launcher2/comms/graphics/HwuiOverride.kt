package de.mm20.launcher2.comms.graphics

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** SDK-independent verification of the exact strings Android 16 HWUI consumes. */
internal object HwuiOverride {
    const val PROPERTY = "debug.hwui.renderer"
    const val PLATFORM_DEFAULT = "ro.hwui.use_vulkan"
    const val DEFAULT = "default"
    const val VULKAN = "vulkan"
    const val OPENGL = "opengl"

    fun propertyValue(mode: String): String? = when (mode) {
        DEFAULT -> ""
        VULKAN -> "skiavk"
        OPENGL -> "skiagl"
        else -> null
    }

    fun supportsVulkan(advertised: Boolean, platformDefault: String?): Boolean =
        advertised || platformDefault?.trim()?.lowercase() in setOf("1", "true", "y", "yes", "on")

    fun adbCommand(mode: String): String? = propertyValue(mode)?.let { value ->
        if (value.isEmpty()) "adb shell 'setprop $PROPERTY \"\"'" else "adb shell setprop $PROPERTY $value"
    }
}

/**
 * A successful return code isn't confirmation. Continue through the available transports until
 * a successful read returns the exact requested property (including an explicit empty value).
 */
internal suspend fun writeVerifiedHwuiOverride(
    value: String,
    read: suspend () -> String?,
    writers: List<suspend (String) -> Boolean>,
): Boolean {
    if (read() == value) return true
    for (writer in writers) {
        if (writer(value) && read() == value) return true
    }
    return false
}


// INVARIANT: Once started, a bounded property change and its verified save finish together.
internal suspend fun applyVerifiedHwuiChange(
    apply: suspend () -> HwuiRenderer.Result,
    save: suspend () -> Unit,
): HwuiRenderer.Result {
    currentCoroutineContext().ensureActive()
    return withContext(NonCancellable) {
        apply().also { result ->
            if (result == HwuiRenderer.Result.Applied) save()
        }
    }
}
