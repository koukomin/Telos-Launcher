package com.dimitris.telos.desktop

import java.io.File

object AndroidRuntimeManager {
    private val safePkgRegex = Regex("^[a-zA-Z0-9._-]+$")

    fun commandExists(cmd: String): Boolean {
        val path = System.getenv("PATH") ?: return false
        return path.split(File.pathSeparator).any { dir ->
            val f = File(dir, cmd)
            f.exists() && f.canExecute()
        }
    }

    fun detectStatus(): RuntimeEnvironmentStatus {
        val (distroId, distroLabel) = readOsRelease()
        val pkgMgr = when {
            commandExists("apt-get") -> "apt"
            commandExists("dnf") -> "dnf"
            commandExists("pacman") -> "pacman"
            commandExists("zypper") -> "zypper"
            else -> "unknown"
        }
        val waydroidInstalled = commandExists("waydroid")
        val waydroidRunning = waydroidInstalled && isWaydroidSessionRunning()
        val atlInstalled = commandExists("android-translation-layer") || commandExists("atl")
        val binder = File("/dev/binder").exists() ||
            File("/dev/binderfs").exists() ||
            runQuietOk(listOf("modinfo", "binder_linux"))

        return RuntimeEnvironmentStatus(
            distroId = distroId,
            distroLabel = distroLabel,
            packageManager = pkgMgr,
            waydroidInstalled = waydroidInstalled,
            waydroidRunning = waydroidRunning,
            atlInstalled = atlInstalled,
            binderSupported = binder,
        )
    }

    fun launchAndroidPackage(packageName: String, runtime: AndroidRuntime): Pair<Boolean, String> {
        if (!safePkgRegex.matches(packageName)) {
            return false to "Invalid Android package name."
        }
        return try {
            when (runtime) {
                AndroidRuntime.WAYDROID -> {
                    if (!commandExists("waydroid")) return false to "Waydroid is not installed."
                    ProcessBuilder("waydroid", "app", "launch", packageName).start()
                    true to "Launched $packageName via Waydroid."
                }
                AndroidRuntime.ATL -> {
                    val bin = if (commandExists("android-translation-layer")) "android-translation-layer" else "atl"
                    if (!commandExists(bin)) return false to "ATL is not installed."
                    ProcessBuilder(bin, packageName).start()
                    true to "Launched $packageName via ATL."
                }
                AndroidRuntime.ASK -> false to "Select Waydroid or ATL first."
            }
        } catch (e: Exception) {
            false to "Launch failed: ${e.message}"
        }
    }

    fun launchApkFile(apkPath: String, runtime: AndroidRuntime): Pair<Boolean, String> {
        val file = File(apkPath)
        if (!file.exists() || !file.name.endsWith(".apk", ignoreCase = true)) {
            return false to "Please select an existing .apk file."
        }
        return try {
            when (runtime) {
                AndroidRuntime.WAYDROID -> {
                    if (!commandExists("waydroid")) return false to "Waydroid is not installed."
                    ProcessBuilder("waydroid", "app", "install", file.absolutePath).start()
                    true to "Installing ${file.name} inside Waydroid..."
                }
                AndroidRuntime.ATL -> {
                    val bin = if (commandExists("android-translation-layer")) "android-translation-layer" else "atl"
                    if (!commandExists(bin)) return false to "ATL is not installed."
                    ProcessBuilder(bin, file.absolutePath).start()
                    true to "Opening ${file.name} directly with ATL (no VM / no container)..."
                }
                AndroidRuntime.ASK -> false to "Select Waydroid or ATL first."
            }
        } catch (e: Exception) {
            false to "APK launch failed: ${e.message}"
        }
    }

    fun installRuntime(
        runtime: AndroidRuntime,
        source: RuntimeInstallSource,
        onLog: (String) -> Unit
    ): Boolean {
        val rtKey = when (runtime) {
            AndroidRuntime.WAYDROID -> "waydroid"
            AndroidRuntime.ATL -> "atl"
            AndroidRuntime.ASK -> return false
        }
        val scriptCandidates = listOf(
            File("/usr/share/telos-desktop/scripts/install-android-runtime.sh"),
            File("scripts/install-android-runtime.sh"),
            File("tools/telos-linux-de/scripts/install-android-runtime.sh"),
        )
        val script = scriptCandidates.firstOrNull { it.exists() }
        if (script == null) {
            onLog("Installer script not found. Run scripts/install-android-runtime.sh $rtKey ${source.id}")
            return false
        }

        val cmd = if (commandExists("pkexec")) {
            listOf("pkexec", "bash", script.absolutePath, rtKey, source.id)
        } else {
            listOf("bash", script.absolutePath, rtKey, source.id)
        }

        return try {
            onLog("Starting ${runtime.title} installation (${source.label})...")
            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            proc.inputStream.bufferedReader().forEachLine { line -> onLog(line) }
            val code = proc.waitFor()
            if (code == 0) {
                onLog("${runtime.title} installed successfully.")
                true
            } else {
                onLog("Installer exited with code $code.")
                false
            }
        } catch (e: Exception) {
            onLog("Installer error: ${e.message}")
            false
        }
    }

    private fun isWaydroidSessionRunning(): Boolean {
        return try {
            val p = ProcessBuilder("waydroid", "status").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out.contains("RUNNING", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    private fun runQuietOk(cmd: List<String>): Boolean {
        return try {
            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            p.waitFor() == 0
        } catch (_: Exception) {
            false
        }
    }

    private fun readOsRelease(): Pair<String, String> {
        val f = File("/etc/os-release")
        if (!f.exists()) return "linux" to "Linux"
        var id = "linux"
        var pretty = "Linux"
        f.forEachLine { line ->
            if (line.startsWith("ID=")) id = line.removePrefix("ID=").trim('"')
            if (line.startsWith("PRETTY_NAME=")) pretty = line.removePrefix("PRETTY_NAME=").trim('"')
        }
        return id to pretty
    }
}
