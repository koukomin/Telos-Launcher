package de.mm20.launcher2.ui.system

import android.os.Build
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

enum class ThermalLevel {
    Cool,
    Warm,
    Hot,
    Critical,
}

data class LogcatEntry(
    val timestamp: String,
    val level: Char,
    val tag: String,
    val message: String,
)

/**
 * 2026 Power Tools for Telos System:
 * - Live battery charging wattage (W) & thermal classification + charge limit alert
 * - Shizuku/Root animation scale sliders, self-permission grant, deep cache trim, ART profile compiler
 * - Structured Logcat parser & exportable device specs summary
 */
object SystemPowerTools {

    private val SAFE_PKG_REGEX = Regex("^[a-zA-Z0-9._]+$")
    private val SAFE_PERMISSIONS = setOf(
        "android.permission.WRITE_SECURE_SETTINGS",
        "android.permission.DUMP",
        "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.READ_LOGS",
    )
    private val SAFE_ART_MODES = setOf("speed-profile", "speed", "everything", "quicken", "verify")
    private val LOGCAT_THREADTIME_REGEX = Regex(
        """^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3})\s+\d+\s+\d+\s+([VDIWEF])\s+([^:]+):\s*(.*)$""",
    )

    /** Computes live battery wattage from voltage (mV) and current (uA). */
    fun computeChargingWatts(voltageMv: Int, currentUa: Int): Double {
        if (voltageMv <= 0) return 0.0
        val volts = voltageMv / 1000.0
        val amps = abs(currentUa) / 1_000_000.0
        return volts * amps
    }

    fun classifyThermalState(tempCelsius: Float): ThermalLevel = when {
        tempCelsius < 36f -> ThermalLevel.Cool
        tempCelsius < 41f -> ThermalLevel.Warm
        tempCelsius < 45f -> ThermalLevel.Hot
        else -> ThermalLevel.Critical
    }

    fun shouldTriggerChargeLimitAlert(levelPct: Int, isCharging: Boolean, limitPct: Int = 80): Boolean =
        isCharging && limitPct in 50..95 && levelPct >= limitPct

    suspend fun setAnimationScale(scale: Float): Boolean = withContext(Dispatchers.IO) {
        val clamped = scale.coerceIn(0f, 2f)
        val formatted = String.format(Locale.US, "%.2f", clamped)
        val cmd = "settings put global window_animation_scale $formatted && " +
            "settings put global transition_animation_scale $formatted && " +
            "settings put global animator_duration_scale $formatted"
        TelosShellEngine.execResult(cmd, timeoutMs = 8_000L).isSuccess
    }

    suspend fun grantSelfPermission(packageName: String, permission: String): Boolean = withContext(Dispatchers.IO) {
        if (!SAFE_PKG_REGEX.matches(packageName) || permission !in SAFE_PERMISSIONS) return@withContext false
        TelosShellEngine.execResult("pm grant $packageName $permission", timeoutMs = 8_000L).isSuccess
    }

    suspend fun trimAllAppCaches(): Boolean = withContext(Dispatchers.IO) {
        TelosShellEngine.execResult("pm trim-caches 999999999999", timeoutMs = 20_000L).isSuccess
    }

    suspend fun compileAppArtProfile(packageName: String, mode: String = "speed-profile"): Boolean = withContext(Dispatchers.IO) {
        if (!SAFE_PKG_REGEX.matches(packageName) || mode !in SAFE_ART_MODES) return@withContext false
        TelosShellEngine.execResult("cmd package compile -m $mode -f $packageName", timeoutMs = 60_000L).isSuccess
    }

    fun parseLogcatLine(line: String): LogcatEntry? {
        val m = LOGCAT_THREADTIME_REGEX.matchEntire(line.trim()) ?: return null
        return LogcatEntry(
            timestamp = m.groupValues[1],
            level = m.groupValues[2].first(),
            tag = m.groupValues[3].trim(),
            message = m.groupValues[4],
        )
    }

    fun formatDeviceSpecsSummary(
        manufacturer: String = Build.MANUFACTURER,
        model: String = Build.MODEL,
        androidVersion: String = Build.VERSION.RELEASE,
        sdkInt: Int = Build.VERSION.SDK_INT,
        abis: List<String> = Build.SUPPORTED_ABIS.toList(),
        kernel: String = System.getProperty("os.version").orEmpty(),
    ): String = buildString {
        appendLine("Device: $manufacturer $model")
        appendLine("Android: $androidVersion (API $sdkInt)")
        appendLine("ABIs: ${abis.joinToString(", ")}")
        if (kernel.isNotBlank()) append("Kernel: $kernel")
    }.trim()
}
