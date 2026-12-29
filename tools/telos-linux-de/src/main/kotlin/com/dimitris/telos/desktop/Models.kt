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

data class TelosDesktopConfig(
    val defaultAndroidRuntime: AndroidRuntime = AndroidRuntime.ASK,
    val preferredInstallSource: RuntimeInstallSource = RuntimeInstallSource.DISTRO,
    val pinnedAppIds: List<String> = emptyList(),
    val autoCheckUpdates: Boolean = true,
)
