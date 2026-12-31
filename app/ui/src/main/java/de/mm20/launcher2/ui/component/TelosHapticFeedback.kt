package de.mm20.launcher2.ui.component

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

/**
 * Haptic tokens for Telos surfaces.
 *
 * Unlike driving the [Vibrator] directly, these respect the system
 * "touch feedback" setting ([Settings.System.HAPTIC_FEEDBACK_ENABLED]),
 * matching what Compose's LocalHapticFeedback does elsewhere in the UI.
 */
object TelosHapticFeedback {

    fun performTick(context: Context) =
        vibrate(context, VibrationEffect.EFFECT_TICK, fallbackMs = 5)

    fun performClick(context: Context) =
        vibrate(context, VibrationEffect.EFFECT_CLICK, fallbackMs = 12)

    fun performLongPress(context: Context) =
        vibrate(context, VibrationEffect.EFFECT_HEAVY_CLICK, fallbackMs = 25)

    @Suppress("MissingPermission")
    private fun vibrate(context: Context, predefinedEffect: Int, fallbackMs: Long) {
        runCatching {
            val enabled = Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
            if (!enabled) return
            if (Build.VERSION.SDK_INT >= 31) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createPredefined(predefinedEffect))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                @Suppress("DEPRECATION")
                v?.vibrate(fallbackMs)
            }
        }
    }
}
