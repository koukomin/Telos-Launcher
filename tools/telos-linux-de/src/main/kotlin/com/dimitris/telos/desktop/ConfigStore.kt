package com.dimitris.telos.desktop

import java.io.File
import java.util.Properties

object ConfigStore {
    private val configDir: File
        get() {
            val xdg = System.getenv("XDG_CONFIG_HOME")
            val root = if (!xdg.isNullOrBlank()) File(xdg) else File(System.getProperty("user.home"), ".config")
            return File(root, "telos-desktop")
        }

    private val configFile: File
        get() = File(configDir, "config.properties")

    fun load(): TelosDesktopConfig {
        return try {
            if (!configFile.exists()) return TelosDesktopConfig()
            val props = Properties()
            configFile.inputStream().use { props.load(it) }
            val rtId = props.getProperty("defaultAndroidRuntime", "ask")
            val srcId = props.getProperty("preferredInstallSource", "distro")
            val powerId = props.getProperty("powerProfile", "balanced")
            val pinned = props.getProperty("pinnedAppIds", "")
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val places = props.getProperty("fileManagerPlaces", "")
                .split('|')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            TelosDesktopConfig(
                defaultAndroidRuntime = AndroidRuntime.entries.firstOrNull { it.id == rtId } ?: AndroidRuntime.ASK,
                preferredInstallSource = RuntimeInstallSource.entries.firstOrNull { it.id == srcId } ?: RuntimeInstallSource.DISTRO,
                pinnedAppIds = pinned,
                autoCheckUpdates = props.getProperty("autoCheckUpdates", "true").toBooleanStrictOrNull() ?: true,
                accentId = props.getProperty("accentId", "win11-blue"),
                wallpaperPath = props.getProperty("wallpaperPath", ""),
                wallpaperMode = props.getProperty("wallpaperMode", "fill"),
                wallpaperColorHex = props.getProperty("wallpaperColorHex", "#141A24"),
                gtkTheme = props.getProperty("gtkTheme", ""),
                windowTheme = props.getProperty("windowTheme", "TelosWin11Dark"),
                iconTheme = props.getProperty("iconTheme", ""),
                cursorTheme = props.getProperty("cursorTheme", ""),
                cursorSize = (props.getProperty("cursorSize", "24").toIntOrNull() ?: 24).coerceIn(16, 64),
                displayOutput = props.getProperty("displayOutput", ""),
                displayResolution = props.getProperty("displayResolution", ""),
                displayRefreshHz = props.getProperty("displayRefreshHz", ""),
                nightLightEnabled = props.getProperty("nightLightEnabled", "false").toBooleanStrictOrNull() ?: false,
                nightLightTempK = (props.getProperty("nightLightTempK", "4200").toIntOrNull() ?: 4200).coerceIn(2700, 6500),
                displayScale = (props.getProperty("displayScale", "1.0").toDoubleOrNull() ?: 1.0).coerceIn(1.0, 2.0),
                powerProfile = PowerProfile.entries.firstOrNull { it.id == powerId } ?: PowerProfile.BALANCED,
                showDesktopWidgets = props.getProperty("showDesktopWidgets", "true").toBooleanStrictOrNull() ?: true,
                clipboardHistoryEnabled = props.getProperty("clipboardHistoryEnabled", "true").toBooleanStrictOrNull() ?: true,
                virtualDesktopCount = (props.getProperty("virtualDesktopCount", "4").toIntOrNull() ?: 4).coerceIn(2, 8),
                fileManagerPlaces = places,
                showHiddenFiles = props.getProperty("showHiddenFiles", "false").toBooleanStrictOrNull() ?: false,
                fileViewMode = props.getProperty("fileViewMode", "list"),
            )
        } catch (_: Exception) {
            TelosDesktopConfig()
        }
    }

    fun save(cfg: TelosDesktopConfig) {
        try {
            configDir.mkdirs()
            val props = Properties()
            props.setProperty("defaultAndroidRuntime", cfg.defaultAndroidRuntime.id)
            props.setProperty("preferredInstallSource", cfg.preferredInstallSource.id)
            props.setProperty("pinnedAppIds", cfg.pinnedAppIds.joinToString(","))
            props.setProperty("autoCheckUpdates", cfg.autoCheckUpdates.toString())
            props.setProperty("accentId", cfg.accentId)
            props.setProperty("wallpaperPath", cfg.wallpaperPath)
            props.setProperty("wallpaperMode", cfg.wallpaperMode)
            props.setProperty("wallpaperColorHex", cfg.wallpaperColorHex)
            props.setProperty("gtkTheme", cfg.gtkTheme)
            props.setProperty("windowTheme", cfg.windowTheme)
            props.setProperty("iconTheme", cfg.iconTheme)
            props.setProperty("cursorTheme", cfg.cursorTheme)
            props.setProperty("cursorSize", cfg.cursorSize.toString())
            props.setProperty("displayOutput", cfg.displayOutput)
            props.setProperty("displayResolution", cfg.displayResolution)
            props.setProperty("displayRefreshHz", cfg.displayRefreshHz)
            props.setProperty("nightLightEnabled", cfg.nightLightEnabled.toString())
            props.setProperty("nightLightTempK", cfg.nightLightTempK.toString())
            props.setProperty("displayScale", cfg.displayScale.toString())
            props.setProperty("powerProfile", cfg.powerProfile.id)
            props.setProperty("showDesktopWidgets", cfg.showDesktopWidgets.toString())
            props.setProperty("clipboardHistoryEnabled", cfg.clipboardHistoryEnabled.toString())
            props.setProperty("virtualDesktopCount", cfg.virtualDesktopCount.toString())
            props.setProperty("fileManagerPlaces", cfg.fileManagerPlaces.joinToString("|"))
            props.setProperty("showHiddenFiles", cfg.showHiddenFiles.toString())
            props.setProperty("fileViewMode", cfg.fileViewMode)
            configFile.outputStream().use { props.store(it, "Telos Linux Desktop Environment configuration") }
        } catch (_: Exception) {
            // Best-effort persistence
        }
    }
}
