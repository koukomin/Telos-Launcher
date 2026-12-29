package com.dimitris.telos.desktop

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object AndroidRuntimeManager {
    private val safePkgRegex = Regex("^[a-zA-Z0-9._-]+$")

    private val commandCache = ConcurrentHashMap<String, Boolean>()

    fun clearCommandCache() = commandCache.clear()

    fun commandExists(cmd: String): Boolean {
        if (cmd.isBlank()) return false
        return commandCache.getOrPut(cmd) {
            val path = System.getenv("PATH") ?: return@getOrPut false
            path.split(File.pathSeparator).any { dir ->
                val f = File(dir, cmd)
                f.exists() && f.canExecute()
            }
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

    fun runCaptureWithTimeout(cmd: List<String>, timeoutSeconds: Long = 3): Pair<Int, String>? {
        return try {
            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val buf = StringBuilder()
            val reader = Thread {
                try {
                    p.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                        val tmp = CharArray(2048)
                        while (true) {
                            val n = r.read(tmp)
                            if (n < 0) break
                            buf.append(tmp, 0, n)
                        }
                    }
                } catch (_: Exception) {
                    // Process terminated
                }
            }.apply { isDaemon = true; start() }
            val finished = p.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                reader.join(500)
                return null
            }
            reader.join(1000)
            p.exitValue() to buf.toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun isWaydroidSessionRunning(): Boolean {
        val res = runCaptureWithTimeout(listOf("waydroid", "status"), timeoutSeconds = 3) ?: return false
        return res.second.contains("RUNNING", ignoreCase = true)
    }

    private fun runQuietOk(cmd: List<String>): Boolean {
        return try {
            val p = ProcessBuilder(cmd)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            val finished = p.waitFor(3, TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                return false
            }
            p.exitValue() == 0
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
