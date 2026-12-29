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
            val pinned = props.getProperty("pinnedAppIds", "")
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            TelosDesktopConfig(
                defaultAndroidRuntime = AndroidRuntime.entries.firstOrNull { it.id == rtId } ?: AndroidRuntime.ASK,
                preferredInstallSource = RuntimeInstallSource.entries.firstOrNull { it.id == srcId } ?: RuntimeInstallSource.DISTRO,
                pinnedAppIds = pinned,
                autoCheckUpdates = props.getProperty("autoCheckUpdates", "true").toBooleanStrictOrNull() ?: true,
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
            configFile.outputStream().use { props.store(it, "Telos Linux Desktop Environment configuration") }
        } catch (_: Exception) {
            // Best-effort persistence
        }
    }
}
