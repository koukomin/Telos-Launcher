package de.mm20.launcher2.ui.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.ui.graphics.Color

enum class FlashlightPreset(val label: String, val color: Color) {
    NORMAL("Normal", Color.White),
    NIGHT_VISION("Night Red", Color(0xFFFF1744)),
    READING_WARM("Warm 2700K", Color(0xFFFFB74D)),
    SOS("SOS", Color(0xFFFF9100)),
    HAZARD("Hazard", Color(0xFFFFD600)),
}

data class FlashlightBatteryHealth(
    val percent: Int,
    val temperatureC: Float,
    val shouldThrottle: Boolean,
)

/**
 * 2026 Power Tools for Telos Flashlight:
 * - Persistent LED brightness & sleep timer preferences
 * - Battery & thermal guard (warns / auto-shuts off when battery <= 10% or temp >= 45°C)
 * - Auto-off sleep timer presets (Off, 5m, 15m, 30m, 60m)
 * - Quick lighting presets (Normal, Night Vision Red, Warm 2700K, SOS, Hazard)
 */
object FlashlightPowerTools {
    private const val PREFS_NAME = "telos_flashlight_prefs"
    private const val KEY_STRENGTH = "saved_torch_strength"
    private const val KEY_TIMER_MINUTES = "sleep_timer_minutes"
    private const val KEY_THERMAL_GUARD = "thermal_guard_enabled"

    val SLEEP_TIMER_OPTIONS_MIN = listOf(0, 5, 15, 30, 60)

    fun savedStrength(context: Context, maxStrength: Int): Float {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getFloat(KEY_STRENGTH, maxStrength.toFloat())
        return stored.coerceIn(1f, maxStrength.coerceAtLeast(1).toFloat())
    }

    fun saveStrength(context: Context, strength: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putFloat(KEY_STRENGTH, strength).apply()
    }

    fun sleepTimerMinutes(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_TIMER_MINUTES, 0)

    fun setSleepTimerMinutes(context: Context, minutes: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_TIMER_MINUTES, minutes.coerceAtLeast(0)).apply()
    }

    fun isThermalGuardEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_THERMAL_GUARD, true)

    fun setThermalGuardEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_THERMAL_GUARD, enabled).apply()
    }

    fun evaluateBatteryHealth(percent: Int, tempTenthsC: Int): FlashlightBatteryHealth {
        val tempC = tempTenthsC / 10f
        val shouldThrottle = (percent in 1..10) || tempC >= 45.0f
        return FlashlightBatteryHealth(percent = percent, temperatureC = tempC, shouldThrottle = shouldThrottle)
    }

    fun readBatteryHealth(context: Context): FlashlightBatteryHealth? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else -1
        return evaluateBatteryHealth(pct, tempTenths)
    }

    fun formatTimerLabel(minutes: Int): String = if (minutes <= 0) "Off" else "${minutes}m"
}
