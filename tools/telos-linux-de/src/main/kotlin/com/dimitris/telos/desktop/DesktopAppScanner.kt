package com.dimitris.telos.desktop

import java.io.File

object DesktopAppScanner {
    private val homeDir = System.getProperty("user.home") ?: ""

    private val searchDirs = listOf(
        File("/usr/share/applications") to AppSource.LINUX,
        File("/usr/local/share/applications") to AppSource.LINUX,
        File(homeDir, ".local/share/applications") to AppSource.LINUX,
        File("/var/lib/flatpak/exports/share/applications") to AppSource.FLATPAK,
        File(homeDir, ".local/share/flatpak/exports/share/applications") to AppSource.FLATPAK,
        File("/var/lib/snapd/desktop/applications") to AppSource.SNAP,
    )

    val virtualApps: List<DesktopApp> = listOf(
        DesktopApp(
            id = "virtual:files",
            name = "Telos Files",
            comment = "Open your home folder and TelosShared files",
            source = AppSource.VIRTUAL,
            virtualId = "files",
        ),
        DesktopApp(
            id = "virtual:calculator",
            name = "Telos Calculator",
            comment = "Instant math evaluation built straight into Telos",
            source = AppSource.VIRTUAL,
            virtualId = "calculator",
        ),
        DesktopApp(
            id = "virtual:notes",
            name = "Telos Notes",
            comment = "Fast scratchpad saved locally in ~/.config/telos-desktop",
            source = AppSource.VIRTUAL,
            virtualId = "notes",
        ),
        DesktopApp(
            id = "virtual:android-hub",
            name = "Android Runtime Hub",
            comment = "Run APKs via Waydroid or ATL (Distro Repo or Built-in)",
            source = AppSource.VIRTUAL,
            virtualId = "android-hub",
        ),
        DesktopApp(
            id = "virtual:system",
            name = "Telos System",
            comment = "Live charts, hardware probe & adaptive Linux kernel tweaks",
            source = AppSource.VIRTUAL,
            virtualId = "system",
        ),
        DesktopApp(
            id = "virtual:network",
            name = "Telos Network",
            comment = "Live bandwidth graph, Wi-Fi, DNS, ping lab & ports",
            source = AppSource.VIRTUAL,
            virtualId = "network",
        ),
    )

    private val execFieldCodesRegex = Regex("%[fFuUdDnNickvm]")

    fun scanAll(): List<DesktopApp> {
        AndroidRuntimeManager.clearCommandCache()
        LinuxIconGenerator.clearCache()
        val iconCache = HashMap<String, String?>()
        val byName = LinkedHashMap<String, DesktopApp>()
        virtualApps.forEach { byName[it.id] = it }

        for ((dir, source) in searchDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            dir.listFiles { f -> f.isFile && f.name.endsWith(".desktop") }?.forEach { file ->
                val app = parseDesktopFile(file, source, iconCache) ?: return@forEach
                byName.putIfAbsent(app.id, app)
            }
        }

        // Include installed Waydroid Android apps if available
        scanWaydroidApps().forEach { app -> byName.putIfAbsent(app.id, app) }

        return byName.values.sortedWith(
            compareBy<DesktopApp> { it.source != AppSource.VIRTUAL }
                .thenBy { it.name.lowercase() }
        )
    }

    private fun parseDesktopFile(file: File, source: AppSource, iconCache: MutableMap<String, String?>): DesktopApp? {
        return try {
            var inDesktopEntry = false
            var name: String? = null
            var comment = ""
            var exec = ""
            var iconName: String? = null
            var noDisplay = false
            var hidden = false
            var type = "Application"
            var categories = emptyList<String>()

            file.forEachLine(Charsets.UTF_8) { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEachLine
                if (line.startsWith("[") && line.endsWith("]")) {
                    inDesktopEntry = line == "[Desktop Entry]"
                    return@forEachLine
                }
                if (!inDesktopEntry) return@forEachLine
                val eq = line.indexOf('=')
                if (eq <= 0) return@forEachLine
                val key = line.substring(0, eq).trim()
                val value = line.substring(eq + 1).trim()
                when (key) {
                    "Type" -> type = value
                    "Name" -> if (name == null) name = value
                    "Comment" -> if (comment.isEmpty()) comment = value
                    "Exec" -> exec = value
                    "Icon" -> iconName = value
                    "NoDisplay" -> noDisplay = value.equals("true", ignoreCase = true)
                    "Hidden" -> hidden = value.equals("true", ignoreCase = true)
                    "Categories" -> categories = value.split(';').filter { it.isNotBlank() }
                }
            }

            if (type != "Application" || noDisplay || hidden || name.isNullOrBlank() || exec.isBlank()) {
                return null
            }

            val pkg = if (exec.contains("waydroid app launch")) {
                exec.substringAfter("waydroid app launch").trim().split(' ').firstOrNull()
            } else null

            DesktopApp(
                id = "${source.name.lowercase()}:${file.nameWithoutExtension}",
                name = name!!,
                comment = comment,
                exec = exec,
                desktopFilePath = file.absolutePath,
                iconPath = iconName?.let { key -> iconCache.getOrPut(key) { resolveIconPath(key) } },
                categories = categories,
                source = if (pkg != null) AppSource.ANDROID else source,
                packageName = pkg,
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun scanWaydroidApps(): List<DesktopApp> {
        if (!AndroidRuntimeManager.commandExists("waydroid")) return emptyList()
        return try {
            val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("waydroid", "app", "list"), timeoutSeconds = 4)
                ?: return emptyList()
            val output = res.second
            val apps = mutableListOf<DesktopApp>()
            var curName: String? = null
            output.lineSequence().forEach { raw ->
                val line = raw.trim()
                if (line.startsWith("Name:")) {
                    curName = line.removePrefix("Name:").trim()
                } else if (line.startsWith("packageName:") && curName != null) {
                    val pkg = line.removePrefix("packageName:").trim()
                    if (pkg.isNotBlank()) {
                        apps.add(
                            DesktopApp(
                                id = "android:$pkg",
                                name = curName!!,
                                comment = pkg,
                                source = AppSource.ANDROID,
                                packageName = pkg,
                            )
                        )
                    }
                    curName = null
                }
            }
            apps
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun resolveIconPath(icon: String?): String? {
        if (icon.isNullOrBlank()) return null
        val direct = File(icon)
        if (direct.isAbsolute && direct.exists()) return direct.absolutePath
        val exts = listOf("png", "svg", "xpm")
        val roots = listOf(
            "/usr/share/icons/hicolor/128x128/apps",
            "/usr/share/icons/hicolor/64x64/apps",
            "/usr/share/icons/hicolor/48x48/apps",
            "/usr/share/icons/hicolor/scalable/apps",
            "/usr/share/pixmaps",
            "$homeDir/.local/share/icons/hicolor/128x128/apps",
            "/var/lib/flatpak/exports/share/icons/hicolor/128x128/apps",
        )
        for (root in roots) {
            for (ext in exts) {
                val f = File(root, "$icon.$ext")
                if (f.exists()) return f.absolutePath
            }
        }
        return null
    }

    fun launchLinuxApp(app: DesktopApp): Boolean {
        return try {
            if (app.desktopFilePath.isNotBlank() && AndroidRuntimeManager.commandExists("gtk-launch")) {
                val desktopId = File(app.desktopFilePath).nameWithoutExtension
                ProcessBuilder("gtk-launch", desktopId)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                true
            } else {
                val cleaned = app.exec
                    .replace(execFieldCodesRegex, "")
                    .trim()
                val args = splitCommand(cleaned)
                if (args.isEmpty()) return false
                ProcessBuilder(args)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun splitCommand(cmd: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inDouble = false
        var inSingle = false
        var escaped = false
        for (c in cmd) {
            when {
                escaped -> {
                    current.append(c)
                    escaped = false
                }
                c == '\\' && !inSingle -> escaped = true
                c == '"' && !inSingle -> inDouble = !inDouble
                c == '\'' && !inDouble -> inSingle = !inSingle
                c.isWhitespace() && !inDouble && !inSingle -> {
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(c)
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }
}
