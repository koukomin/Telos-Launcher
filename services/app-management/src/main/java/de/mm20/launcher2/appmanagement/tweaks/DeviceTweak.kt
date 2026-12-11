package de.mm20.launcher2.appmanagement.tweaks

import de.mm20.launcher2.preferences.TweaksGroup

enum class DeviceTweak(val table: String, val key: String, private val on: String = "1", private val off: String = "0") {
    ClockSeconds("secure", "clock_seconds"),
    PeakRefresh120("system", "peak_refresh_rate", "120.0", "60.0"),
    AlwaysOnDisplay("secure", "doze_always_on"),
    LegacySafeVolume("global", "audio_safe_volume_state", "2", "1"),
    CallVibration("system", "vibrate_on_call_connected"),
    MobileDataAlwaysOn("global", "mobile_data_always_on");

    internal fun writeCommand(enabled: Boolean) = "settings put $table $key ${if (enabled) on else off}"
    internal val readCommand get() = "settings get $table $key"

    fun readEnabled(raw: String?): Boolean? {
        val value = raw?.trim()
        return when (this) {
            PeakRefresh120 -> value?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }?.let { it >= 120f }
            LegacySafeVolume -> when (value) {
                "2" -> true
                "1", "3" -> false
                else -> null
            }
            else -> when (value) {
                "1" -> true
                "0" -> false
                else -> null
            }
        }
    }

    fun saved(group: TweaksGroup) = when (this) {
        ClockSeconds -> group.clockSeconds
        PeakRefresh120 -> group.peakRefresh120
        AlwaysOnDisplay -> group.alwaysOnDisplay
        LegacySafeVolume -> group.disableSafeVolume
        CallVibration -> group.callVibrateConnect
        MobileDataAlwaysOn -> group.mobileDataAlwaysOn
    }
}

internal data class DeviceTweakHardware(
    val refreshRates: List<Float> = emptyList(),
    val alwaysOnDisplay: Boolean = false,
    val legacySafeVolume: Boolean = false,
    val callVibration: Boolean = false,
    val mobileData: Boolean = false,
)

data class DeviceTweakSnapshot(val supported: Set<DeviceTweak>, val values: Map<DeviceTweak, Boolean>)

// INVARIANT: Reading a setting does not create it. Unknown OEM-only controls stay hidden.
internal suspend fun probeTweaks(
    hardware: DeviceTweakHardware,
    read: suspend (DeviceTweak) -> String?,
): DeviceTweakSnapshot {
    val supported = mutableSetOf<DeviceTweak>()
    val values = mutableMapOf<DeviceTweak, Boolean>()
    suspend fun check(tweak: DeviceTweak, candidate: Boolean, requireSetting: Boolean = false) {
        if (!candidate) return
        val value = tweak.readEnabled(read(tweak))
        if (value != null || !requireSetting) supported.add(tweak)
        if (value != null) values[tweak] = value
    }
    check(DeviceTweak.ClockSeconds, candidate = true, requireSetting = true)
    check(DeviceTweak.PeakRefresh120, hardware.refreshRates.any { it in 119.5f..120.5f })
    check(DeviceTweak.AlwaysOnDisplay, hardware.alwaysOnDisplay)
    check(DeviceTweak.LegacySafeVolume, hardware.legacySafeVolume, requireSetting = true)
    check(DeviceTweak.CallVibration, hardware.callVibration, requireSetting = true)
    check(DeviceTweak.MobileDataAlwaysOn, hardware.mobileData)
    return DeviceTweakSnapshot(supported, values)
}
