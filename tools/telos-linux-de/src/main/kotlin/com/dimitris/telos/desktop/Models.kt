package com.dimitris.telos.desktop

enum class AppSource(val label: String) {
    LINUX("Linux"),
    FLATPAK("Flatpak"),
    SNAP("Snap"),
    ANDROID("Android"),
    VIRTUAL("Telos Virtual"),
}

enum class AndroidRuntime(val id: String, val title: String, val subtitle: String) {
    ASK(
        id = "ask",
        title = "Always Ask",
        subtitle = "Prompt between Waydroid and ATL when launching Android apps"
    ),
    WAYDROID(
        id = "waydroid",
        title = "Waydroid (LXC Container)",
        subtitle = "Full Android compatibility with near-native CPU/GPU speed (no VM)"
    ),
    ATL(
        id = "atl",
        title = "ATL (Android Translation Layer)",
        subtitle = "Lightweight experimental runtime without container or VM (simple APKs)"
    ),
}

enum class RuntimeInstallSource(val id: String, val label: String) {
    DISTRO("distro", "Distro Repository"),
    BUILTIN("builtin", "Built-in Telos Installer"),
}

enum class PowerProfile(val id: String, val label: String) {
    POWER_SAVER("power-saver", "Power Saver"),
    BALANCED("balanced", "Balanced"),
    PERFORMANCE("performance", "Performance"),
}

data class AccentPreset(
    val id: String,
    val label: String,
    val primaryHex: Long,
    val softHex: Long,
)

val TELOS_ACCENT_PRESETS = listOf(
    AccentPreset("win11-blue", "Windows 11 Blue", 0xFF0067C0, 0xFF60CDFF),
    AccentPreset("plasma-breeze", "Plasma Breeze", 0xFF1D99F3, 0xFF3DAEE9),
    AccentPreset("telos-indigo", "Telos Indigo", 0xFF6366F1, 0xFF818CF8),
    AccentPreset("emerald", "Emerald", 0xFF10B981, 0xFF6CCB5F),
    AccentPreset("amber", "Amber", 0xFFD97706, 0xFFFBBF24),
    AccentPreset("rose", "Rose", 0xFFE11D48, 0xFFFB7185),
)

val WALLPAPER_COLOR_PRESETS = listOf(
    "#141A24" to "Win11 Midnight",
    "#202020" to "Mica Graphite",
    "#0B1220" to "Obsidian",
    "#1E1B2E" to "Deep Indigo",
    "#0F2027" to "Teal Dusk",
    "#1B241E" to "Forest Dark",
)

data class DisplayModeInfo(
    val width: Int,
    val height: Int,
    val refreshHz: String,
    val current: Boolean = false,
) {
    val resolution: String get() = "${width}x${height}"
    val label: String get() = "${width}x${height} @ ${refreshHz}Hz"
}

data class DisplayOutputInfo(
    val name: String,
    val currentResolution: String,
    val currentRefreshHz: String,
    val currentScale: Double,
    val modes: List<DisplayModeInfo>,
)

data class DesktopApp(
    val id: String,
    val name: String,
    val comment: String = "",
    val exec: String = "",
    val desktopFilePath: String = "",
    val iconPath: String? = null,
    val categories: List<String> = emptyList(),
    val source: AppSource = AppSource.LINUX,
    val packageName: String? = null,
    val virtualId: String? = null,
)

data class RuntimeEnvironmentStatus(
    val distroId: String,
    val distroLabel: String,
    val packageManager: String,
    val waydroidInstalled: Boolean,
    val waydroidRunning: Boolean,
    val atlInstalled: Boolean,
    val binderSupported: Boolean,
)

data class SystemStats(
    val cpuPercent: Int = 0,
    val cpuCores: Int = 1,
    val ramUsedGb: Double = 0.0,
    val ramTotalGb: Double = 0.0,
    val ramPercent: Int = 0,
    val diskUsedGb: Double = 0.0,
    val diskTotalGb: Double = 0.0,
    val diskPercent: Int = 0,
    val batteryPercent: Int? = null,
    val batteryCharging: Boolean = false,
    val uptimeLabel: String = "",
)

data class TelosDesktopConfig(
    val defaultAndroidRuntime: AndroidRuntime = AndroidRuntime.ASK,
    val preferredInstallSource: RuntimeInstallSource = RuntimeInstallSource.DISTRO,
    val pinnedAppIds: List<String> = emptyList(),
    val autoCheckUpdates: Boolean = true,
    val accentId: String = "win11-blue",
    val wallpaperPath: String = "",
    val wallpaperMode: String = "fill",
    val wallpaperColorHex: String = "#141A24",
    val gtkTheme: String = "",
    val windowTheme: String = "TelosWin11Dark",
    val iconTheme: String = "",
    val cursorTheme: String = "",
    val cursorSize: Int = 24,
    val displayOutput: String = "",
    val displayResolution: String = "",
    val displayRefreshHz: String = "",
    val nightLightEnabled: Boolean = false,
    val nightLightTempK: Int = 4200,
    val displayScale: Double = 1.0,
    val powerProfile: PowerProfile = PowerProfile.BALANCED,
    val showDesktopWidgets: Boolean = true,
    val clipboardHistoryEnabled: Boolean = true,
    val virtualDesktopCount: Int = 4,
    val fileManagerPlaces: List<String> = emptyList(),
    val showHiddenFiles: Boolean = false,
    val fileViewMode: String = "list",
)
