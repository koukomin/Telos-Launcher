package com.dimitris.telos.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.math.pow

private val PlasmaBg = Color(0xFF202020)
private val PlasmaCard = Color(0xFF2B2B2B)
private val PlasmaBorder = Color(0xFF3C3C3C)
private val PlasmaText = Color(0xFFF3F3F3)
private val PlasmaMuted = Color(0xFFB4B4B4)

// --- Safe Linux/Wayland System Controls (KDE Plasma core actions) ---
object SystemControls {
    private var nightLightProc: Process? = null
    private var wallpaperProc: Process? = null

    private val VOL_NUM_REGEX = Regex("([0-9]+\\.[0-9]+)")
    private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
    private val XKB_OPT_REGEX = Regex("^[a-z0-9_:]+$")
    private val REPEAT_RATE_REGEX = Regex("<repeatRate>\\d+</repeatRate>")
    private val REPEAT_DELAY_REGEX = Regex("<repeatDelay>\\d+</repeatDelay>")
    private val KEYBOARD_OPEN_TAG_REGEX = Regex("<keyboard(?:\\s[^>]*)?>")
    private val SCREENSHOT_STAMP_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    @Volatile private var lastVolumePct: Int = -1
    @Volatile private var lastBrightnessPct: Int = -1

    fun hasCommand(cmd: String): Boolean = AndroidRuntimeManager.commandExists(cmd)

    private fun runCapture(vararg cmd: String): String? {
        val res = AndroidRuntimeManager.runCaptureWithTimeout(cmd.toList(), timeoutSeconds = 3) ?: return null
        return if (res.first == 0) res.second.trim() else null
    }

    private fun runDetached(vararg cmd: String): Boolean {
        return try {
            ProcessBuilder(*cmd)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun waitForPkill(processName: String) {
        if (!hasCommand("pkill")) return
        try {
            val p = ProcessBuilder("pkill", "-x", processName)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            if (!p.waitFor(1, TimeUnit.SECONDS)) {
                p.destroyForcibly()
            }
        } catch (_: Exception) {
            // Best-effort cleanup
        }
    }

    // Audio (PipeWire wpctl)
    fun getVolumePercent(): Int {
        val out = runCapture("wpctl", "get-volume", "@DEFAULT_AUDIO_SINK@") ?: return 50
        val m = VOL_NUM_REGEX.find(out) ?: return 50
        return (m.groupValues[1].toDouble() * 100).toInt().coerceIn(0, 150)
    }

    fun isMuted(): Boolean {
        val out = runCapture("wpctl", "get-volume", "@DEFAULT_AUDIO_SINK@") ?: return false
        return out.contains("[MUTED]")
    }

    fun setVolumePercent(pct: Int) {
        val clamped = pct.coerceIn(0, 100)
        if (clamped == lastVolumePct) return
        lastVolumePct = clamped
        runDetached("wpctl", "set-volume", "@DEFAULT_AUDIO_SINK@", "${clamped}%")
    }

    fun toggleMute() {
        runDetached("wpctl", "set-mute", "@DEFAULT_AUDIO_SINK@", "toggle")
    }

    // Brightness (brightnessctl)
    fun getBrightnessPercent(): Int? {
        if (!hasCommand("brightnessctl")) return null
        val cur = runCapture("brightnessctl", "g")?.toDoubleOrNull() ?: return null
        val max = runCapture("brightnessctl", "m")?.toDoubleOrNull() ?: return null
        if (max <= 0.0) return null
        return ((cur / max) * 100).toInt().coerceIn(1, 100)
    }

    fun setBrightnessPercent(pct: Int) {
        val clamped = pct.coerceIn(5, 100)
        if (clamped == lastBrightnessPct) return
        lastBrightnessPct = clamped
        runDetached("brightnessctl", "set", "${clamped}%")
    }

    // Power Profile (powerprofilesctl)
    fun setPowerProfile(profile: PowerProfile): Boolean {
        if (!hasCommand("powerprofilesctl")) return false
        return runDetached("powerprofilesctl", "set", profile.id)
    }

    // Night Light / Plasma Night Color (wlsunset / gammastep)
    fun applyNightLight(enabled: Boolean, tempK: Int): String {
        nightLightProc?.destroy()
        nightLightProc = null
        waitForPkill("wlsunset")
        waitForPkill("gammastep")
        if (!enabled) {
            return "Night Light turned off"
        }
        val clamped = tempK.coerceIn(2700, 6500)
        return when {
            hasCommand("wlsunset") -> {
                nightLightProc = ProcessBuilder("wlsunset", "-T", (clamped + 100).toString(), "-t", clamped.toString())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                "Night Light enabled (${clamped}K)"
            }
            hasCommand("gammastep") -> {
                nightLightProc = ProcessBuilder("gammastep", "-O", clamped.toString())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                "Night Light enabled via gammastep (${clamped}K)"
            }
            else -> "Install wlsunset or gammastep for live Night Light"
        }
    }

    // Display Discovery, Resolution, Refresh Rate & Scaling (wlr-randr)
    fun listDisplays(): List<DisplayOutputInfo> {
        val out = runCapture("wlr-randr") ?: return emptyList()
        val outputs = mutableListOf<DisplayOutputInfo>()
        var curName: String? = null
        var curModes = mutableListOf<DisplayModeInfo>()
        var curRes = ""
        var curHz = ""
        var curScale = 1.0

        fun flush() {
            val n = curName ?: return
            outputs.add(DisplayOutputInfo(n, curRes, curHz, curScale, curModes.distinctBy { "${it.width}x${it.height}@${it.refreshHz}" }))
        }

        val modeRegex = Regex("^\\s+(\\d+)x(\\d+)\\s+px,\\s+([0-9.]+)\\s+Hz(.*)$")
        val scaleRegex = Regex("Scale:\\s+([0-9.]+)")

        for (line in out.lines()) {
            if (line.isNotBlank() && !line.startsWith(" ")) {
                flush()
                curName = line.substringBefore(" ").trim()
                curModes = mutableListOf()
                curRes = ""
                curHz = ""
                curScale = 1.0
            } else {
                val m = modeRegex.find(line)
                if (m != null) {
                    val w = m.groupValues[1].toIntOrNull() ?: continue
                    val h = m.groupValues[2].toIntOrNull() ?: continue
                    val hz = "%.0f".format(m.groupValues[3].toDoubleOrNull() ?: 60.0)
                    val isCurrent = m.groupValues[4].contains("current")
                    curModes.add(DisplayModeInfo(w, h, hz, isCurrent))
                    if (isCurrent) {
                        curRes = "${w}x${h}"
                        curHz = hz
                    }
                } else {
                    val s = scaleRegex.find(line)
                    if (s != null) {
                        curScale = s.groupValues[1].toDoubleOrNull() ?: 1.0
                    }
                }
            }
        }
        flush()
        return outputs
    }

    fun applyDisplayMode(output: String, resolution: String, refreshHz: String, scale: Double): String {
        if (!hasCommand("wlr-randr")) return "Install wlr-randr to change resolution, refresh rate, or scale"
        val targetOut = output.ifBlank { listDisplays().firstOrNull()?.name.orEmpty() }
        if (targetOut.isBlank()) return "No Wayland display found"
        val args = mutableListOf("wlr-randr", "--output", targetOut)
        if (resolution.isNotBlank()) {
            val modeArg = if (refreshHz.isNotBlank()) "${resolution}@${refreshHz}Hz" else resolution
            args.addAll(listOf("--mode", modeArg))
        }
        args.addAll(listOf("--scale", "%.2f".format(scale)))
        val ok = runDetached(*args.toTypedArray())
        return if (ok) "Applied ${resolution.ifBlank { "current" }} @ ${refreshHz.ifBlank { "auto" }}Hz (${(scale * 100).toInt()}%) on $targetOut" else "Failed applying display mode"
    }

    fun applyDisplayScale(scale: Double): String = applyDisplayMode("", "", "", scale)

    // Wallpaper Engine (swaybg: image + fit mode OR solid color)
    fun applyWallpaper(path: String, mode: String = "fill", colorHex: String = "#141A24"): String {
        if (!hasCommand("swaybg")) return "Install swaybg to apply custom wallpapers or solid backgrounds"
        wallpaperProc?.destroy()
        waitForPkill("swaybg")
        return if (path.isNotBlank() && File(path).exists()) {
            val validMode = mode.takeIf { it in setOf("fill", "fit", "stretch", "center", "tile") } ?: "fill"
            wallpaperProc = ProcessBuilder("swaybg", "-i", path, "-m", validMode)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            "Wallpaper updated ($validMode)"
        } else {
            val hex = colorHex.takeIf { HEX_COLOR_REGEX.matches(it) } ?: "#141A24"
            wallpaperProc = ProcessBuilder("swaybg", "-c", hex)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            "Background color set to $hex"
        }
    }

    // Theme, Window Decoration, Icon & Cursor Discovery
    private fun themeDirs(): List<File> = listOf(
        File(System.getProperty("user.home"), ".local/share/themes"),
        File(System.getProperty("user.home"), ".themes"),
        File("/usr/share/themes"),
    )

    private fun iconDirs(): List<File> = listOf(
        File(System.getProperty("user.home"), ".local/share/icons"),
        File(System.getProperty("user.home"), ".icons"),
        File("/usr/share/icons"),
    )

    fun listGtkThemes(): List<String> = themeDirs()
        .flatMap { it.listFiles()?.toList().orEmpty() }
        .filter { it.isDirectory && (File(it, "gtk-3.0").isDirectory || File(it, "gtk-4.0").isDirectory) }
        .map { it.name }.distinct().sorted()

    fun listWindowThemes(): List<String> = themeDirs()
        .flatMap { it.listFiles()?.toList().orEmpty() }
        .filter { it.isDirectory && File(it, "openbox-3/themerc").isFile }
        .map { it.name }.distinct().sorted()

    fun listIconThemes(): List<String> = iconDirs()
        .flatMap { it.listFiles()?.toList().orEmpty() }
        .filter { it.isDirectory && it.name != "default" && it.name != "hicolor" && File(it, "index.theme").isFile }
        .map { it.name }.distinct().sorted()

    fun listCursorThemes(): List<String> = iconDirs()
        .flatMap { it.listFiles()?.toList().orEmpty() }
        .filter { it.isDirectory && it.name != "default" && File(it, "cursors").isDirectory }
        .map { it.name }.distinct().sorted()

    fun applyAppearanceThemes(gtkTheme: String, windowTheme: String, iconTheme: String, cursorTheme: String, cursorSize: Int): String {
        val home = File(System.getProperty("user.home"))
        try {
            // 1. Apply via gsettings for Wayland/GTK apps
            if (hasCommand("gsettings")) {
                if (gtkTheme.isNotBlank()) runDetached("gsettings", "set", "org.gnome.desktop.interface", "gtk-theme", gtkTheme)
                if (iconTheme.isNotBlank()) runDetached("gsettings", "set", "org.gnome.desktop.interface", "icon-theme", iconTheme)
                if (cursorTheme.isNotBlank()) runDetached("gsettings", "set", "org.gnome.desktop.interface", "cursor-theme", cursorTheme)
                runDetached("gsettings", "set", "org.gnome.desktop.interface", "cursor-size", cursorSize.toString())
            }
            // 2. Write GTK 3 & GTK 4 settings.ini
            for (sub in listOf(".config/gtk-3.0", ".config/gtk-4.0")) {
                val dir = File(home, sub)
                dir.mkdirs()
                val ini = buildString {
                    appendLine("[Settings]")
                    if (gtkTheme.isNotBlank()) appendLine("gtk-theme-name=$gtkTheme")
                    if (iconTheme.isNotBlank()) appendLine("gtk-icon-theme-name=$iconTheme")
                    if (cursorTheme.isNotBlank()) appendLine("gtk-cursor-theme-name=$cursorTheme")
                    appendLine("gtk-cursor-theme-size=$cursorSize")
                    appendLine("gtk-application-prefer-dark-theme=1")
                }
                File(dir, "settings.ini").writeText(ini)
            }
            // 3. Fallback cursor theme for XWayland/legacy apps
            if (cursorTheme.isNotBlank()) {
                val defDir = File(home, ".icons/default")
                defDir.mkdirs()
                File(defDir, "index.theme").writeText("[Icon Theme]\nInherits=$cursorTheme\n")
            }
            // 4. Update labwc environment (preserving XKB keyboard vars) + window theme & reconfigure
            val labwcDir = File(home, ".config/labwc")
            labwcDir.mkdirs()
            val envUpdates = mutableMapOf("XCURSOR_SIZE" to cursorSize.toString())
            if (cursorTheme.isNotBlank()) envUpdates["XCURSOR_THEME"] = cursorTheme
            updateLabwcEnvironment(envUpdates)

            if (windowTheme.isNotBlank()) {
                val rc = File(labwcDir, "rc.xml")
                if (rc.exists()) {
                    val safeName = windowTheme.replace("<", "").replace(">", "").replace("&", "")
                    val updated = rc.readText().replace(
                        Regex("<theme>\\s*<name>[^<]*</name>"),
                        "<theme>\n    <name>$safeName</name>"
                    )
                    rc.writeText(updated)
                }
            }
            if (hasCommand("labwc")) runDetached("labwc", "--reconfigure")
            return "Applied appearance themes, icons & cursor (${cursorSize}px)"
        } catch (e: Exception) {
            return "Theme update failed: ${e.message}"
        }
    }

    // Network & Bluetooth Quick Actions
    fun isWifiEnabled(): Boolean? {
        if (!hasCommand("nmcli")) return null
        val out = runCapture("nmcli", "radio", "wifi") ?: return null
        return out.equals("enabled", ignoreCase = true)
    }

    fun setWifiEnabled(enabled: Boolean): Boolean {
        if (!hasCommand("nmcli")) return false
        return runDetached("nmcli", "radio", "wifi", if (enabled) "on" else "off")
    }

    fun openNetworkSettings() {
        when {
            hasCommand("nm-connection-editor") -> runDetached("nm-connection-editor")
            hasCommand("gnome-control-center") -> runDetached("gnome-control-center", "wifi")
            hasCommand("kcmshell6") -> runDetached("kcmshell6", "kcm_networkmanagement")
        }
    }

    fun openBluetoothSettings() {
        when {
            hasCommand("blueman-manager") -> runDetached("blueman-manager")
            hasCommand("kcmshell6") -> runDetached("kcmshell6", "kcm_bluetooth")
        }
    }

    fun toggleBluetooth(on: Boolean): Boolean {
        if (!hasCommand("bluetoothctl")) return false
        return runDetached("bluetoothctl", "power", if (on) "on" else "off")
    }

    // KDE Connect
    fun hasKdeConnect(): Boolean = hasCommand("kdeconnect-app") || hasCommand("kdeconnect-cli")
    fun openKdeConnect(): Boolean = when {
        hasCommand("kdeconnect-app") -> runDetached("kdeconnect-app")
        hasCommand("kdeconnect-settings") -> runDetached("kdeconnect-settings")
        else -> false
    }

    // Spectacle-style Screenshot (grim + slurp)
    fun takeScreenshot(mode: String, delaySeconds: Int = 0): String {
        val dir = File(System.getProperty("user.home"), "Pictures/Screenshots")
        dir.mkdirs()
        val stamp = LocalDateTime.now().format(SCREENSHOT_STAMP_FMT)
        val target = File(dir, "Telos-$stamp.png").absolutePath
        if (!hasCommand("grim")) return "Install grim (and slurp for region capture)"
        if (delaySeconds > 0) Thread.sleep(delaySeconds * 1000L)
        return when (mode) {
            "region" -> {
                if (!hasCommand("slurp")) return "Install slurp for region screenshots"
                val geom = runCapture("slurp")?.trim().orEmpty()
                if (geom.isEmpty()) return "Screenshot cancelled"
                val ok = runCapture("grim", "-g", geom, target) != null
                if (ok) "Saved $target" else "Region capture failed"
            }
            else -> {
                val p = ProcessBuilder("grim", target)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                val finished = p.waitFor(8, TimeUnit.SECONDS)
                if (!finished) {
                    p.destroyForcibly()
                    "Screenshot timed out"
                } else if (p.exitValue() == 0) {
                    "Saved $target"
                } else {
                    "Screenshot failed"
                }
            }
        }
    }

    // KRunner shell / URL launcher
    fun runShellCommand(command: String): Boolean {
        if (command.isBlank()) return false
        return try {
            val shell = System.getenv("SHELL")?.takeIf { it.isNotBlank() } ?: "/bin/sh"
            ProcessBuilder(shell, "-c", command).start()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openUrl(url: String): Boolean = runDetached("xdg-open", url)

    // Power & Session Actions
    fun lockScreen() {
        when {
            hasCommand("swaylock") -> runDetached("swaylock", "-f", "-c", "141A24")
            hasCommand("gtklock") -> runDetached("gtklock")
            hasCommand("loginctl") -> runDetached("loginctl", "lock-session")
        }
    }

    fun suspendSystem() = runDetached("systemctl", "suspend")
    fun rebootSystem() = runDetached("systemctl", "reboot")
    fun powerOffSystem() = runDetached("systemctl", "poweroff")

    // Merge key=value updates into ~/.config/labwc/environment without clobbering unrelated vars
    fun updateLabwcEnvironment(updates: Map<String, String>) {
        try {
            val labwcDir = File(System.getProperty("user.home"), ".config/labwc")
            labwcDir.mkdirs()
            val envFile = File(labwcDir, "environment")
            val map = LinkedHashMap<String, String>()
            if (envFile.exists()) {
                envFile.readLines().forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
                        val k = trimmed.substringBefore("=").trim()
                        val v = trimmed.substringAfter("=").trim()
                        if (k.isNotEmpty()) map[k] = v
                    }
                }
            }
            updates.forEach { (k, v) ->
                if (v.isNotBlank()) map[k] = v else map.remove(k)
            }
            envFile.writeText(map.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n")
        } catch (_: Exception) {
            // Best-effort
        }
    }

    // Keyboard layouts, Alt+Shift toggle, Euro symbol (Ctrl+Alt+E), and repeat delay/rate
    fun applyKeyboardSettings(
        layouts: List<String>,
        switchOption: String,
        euroOption: String,
        repeatDelayMs: Int,
        repeatRate: Int,
    ): String {
        val validLayoutCodes = KEYBOARD_LAYOUT_OPTIONS.map { it.code }.toSet()
        val safeLayouts = layouts.map { it.trim().lowercase() }.filter { it in validLayoutCodes }.distinct().ifEmpty { listOf("us") }
        val layoutStr = safeLayouts.joinToString(",")
        val opts = listOf(switchOption.trim(), euroOption.trim())
            .filter { it.matches(XKB_OPT_REGEX) }
            .distinct()
            .joinToString(",")
        val delayClamped = repeatDelayMs.coerceIn(150, 1000)
        val rateClamped = repeatRate.coerceIn(10, 60)

        return try {
            updateLabwcEnvironment(
                mapOf(
                    "XKB_DEFAULT_LAYOUT" to layoutStr,
                    "XKB_DEFAULT_OPTIONS" to opts,
                )
            )
            val rc = File(System.getProperty("user.home"), ".config/labwc/rc.xml")
            if (rc.exists()) {
                var xml = rc.readText()
                xml = if (REPEAT_RATE_REGEX.containsMatchIn(xml)) {
                    xml.replace(REPEAT_RATE_REGEX, "<repeatRate>$rateClamped</repeatRate>")
                } else {
                    KEYBOARD_OPEN_TAG_REGEX.find(xml)?.let { match ->
                        xml.replaceRange(match.range, "${match.value}\n    <repeatRate>$rateClamped</repeatRate>")
                    } ?: xml
                }
                xml = if (REPEAT_DELAY_REGEX.containsMatchIn(xml)) {
                    xml.replace(REPEAT_DELAY_REGEX, "<repeatDelay>$delayClamped</repeatDelay>")
                } else {
                    KEYBOARD_OPEN_TAG_REGEX.find(xml)?.let { match ->
                        xml.replaceRange(match.range, "${match.value}\n    <repeatDelay>$delayClamped</repeatDelay>")
                    } ?: xml
                }
                rc.writeText(xml)
            }
            if (hasCommand("labwc")) runDetached("labwc", "--reconfigure")
            if (hasCommand("setxkbmap")) {
                val cmd = mutableListOf("setxkbmap", "-layout", layoutStr)
                if (opts.isNotBlank()) {
                    cmd.addAll(listOf("-option", "", "-option", opts))
                }
                runDetached(*cmd.toTypedArray())
            }
            if (hasCommand("xset")) {
                runDetached("xset", "r", "rate", delayClamped.toString(), rateClamped.toString())
            }
            "Keyboard applied ($layoutStr · ${delayClamped}ms / ${rateClamped} cps)"
        } catch (e: Exception) {
            "Keyboard update failed: ${e.message}"
        }
    }

    // Do Not Disturb (mako)
    fun setDnd(enabled: Boolean): String {
        if (!hasCommand("makoctl")) return if (enabled) "DND enabled (install mako for live silencing)" else "DND disabled"
        val flag = if (enabled) "-a" else "-r"
        val ok = runDetached("makoctl", "mode", flag, "do-not-disturb")
        return if (ok) {
            if (enabled) "Do Not Disturb enabled" else "Do Not Disturb disabled"
        } else {
            "Could not toggle Do Not Disturb"
        }
    }

    // Media Controls (MPRIS / playerctl)
    fun hasPlayerCtl(): Boolean = hasCommand("playerctl")
    fun mediaControl(action: String): Boolean {
        if (!hasCommand("playerctl")) return false
        val safe = action.takeIf { it in setOf("play-pause", "next", "previous") } ?: return false
        return runDetached("playerctl", safe)
    }

    // Safe RAM & Telos Cache Trim (only touches ~/.cache/telos-desktop)
    fun cleanCachesAndTrimRam(): String {
        var freedBytes = 0L
        try {
            val cacheDir = File(System.getProperty("user.home"), ".cache/telos-desktop")
            if (cacheDir.exists() && cacheDir.isDirectory) {
                cacheDir.walkBottomUp().forEach { f ->
                    if (f != cacheDir) {
                        val len = if (f.isFile) f.length() else 0L
                        if (f.delete()) freedBytes += len
                    }
                }
            }
        } catch (_: Exception) {
            // Best-effort cache cleanup
        }
        val rt = Runtime.getRuntime()
        val beforeUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        System.gc()
        val afterUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        val gcFreedMb = ((beforeUsed - afterUsed).coerceAtLeast(0L)) / 1_048_576.0
        val cacheKb = freedBytes / 1024.0
        return "Trimmed ${"%.1f".format(gcFreedMb)} MB RAM · cleared ${"%.0f".format(cacheKb)} KB cache"
    }

    // Sync virtual desktop count into ~/.config/labwc/rc.xml
    fun updateLabwcDesktopCount(count: Int) {
        try {
            val rc = File(System.getProperty("user.home"), ".config/labwc/rc.xml")
            if (!rc.exists()) return
            val clamped = count.coerceIn(2, 8)
            val updated = rc.readText().replace(
                Regex("<desktops\\s+number=\"\\d+\""),
                "<desktops number=\"$clamped\""
            )
            rc.writeText(updated)
            runDetached("labwc", "--reconfigure")
        } catch (_: Exception) {
            // Best-effort
        }
    }
}

// --- Klipper-style Clipboard History ---
object ClipboardHistory {
    private val items = mutableListOf<String>()

    fun pollCurrent(): List<String> {
        val text = try {
            val sys = Toolkit.getDefaultToolkit().systemClipboard
            if (sys.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                (sys.getData(DataFlavor.stringFlavor) as? String)?.trim()
            } else null
        } catch (_: Exception) {
            null
        }
        if (!text.isNullOrBlank()) {
            synchronized(items) {
                if (items.firstOrNull() != text) {
                    items.remove(text)
                    items.add(0, text)
                    if (items.size > 30) items.removeAt(items.lastIndex)
                }
            }
        }
        return snapshot()
    }

    fun snapshot(): List<String> = synchronized(items) { items.toList() }

    fun copyToClipboard(text: String) {
        try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        } catch (_: Exception) {
            // Best-effort
        }
        synchronized(items) {
            items.remove(text)
            items.add(0, text)
        }
    }

    fun clear() = synchronized(items) { items.clear() }
}

// --- Real Linux System Monitor Reader (KSysGuard / Plasma System Monitor) ---
object SystemMonitorReader {
    private var lastTotal = 0L
    private var lastIdle = 0L

    fun read(): SystemStats {
        val cpuPct = readCpuPercent()
        val (usedGb, totalGb, ramPct) = readMemory()
        val root = File("/")
        val diskTotal = root.totalSpace / 1_073_741_824.0
        val diskFree = root.usableSpace / 1_073_741_824.0
        val diskUsed = (diskTotal - diskFree).coerceAtLeast(0.0)
        val diskPct = if (diskTotal > 0.0) ((diskUsed / diskTotal) * 100).toInt().coerceIn(0, 100) else 0
        val (batPct, charging) = readBattery()
        return SystemStats(
            cpuPercent = cpuPct,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            ramUsedGb = usedGb,
            ramTotalGb = totalGb,
            ramPercent = ramPct,
            diskUsedGb = diskUsed,
            diskTotalGb = diskTotal,
            diskPercent = diskPct,
            batteryPercent = batPct,
            batteryCharging = charging,
            uptimeLabel = readUptime(),
        )
    }

    private val WS_REGEX = Regex("\\s+")
    private val DIGITS_REGEX = Regex("\\d+")

    private fun readCpuPercent(): Int {
        return try {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() } ?: return 0
            val parts = line.trim().split(WS_REGEX).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 4) return 0
            val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
            val total = parts.sum()
            val diffTotal = total - lastTotal
            val diffIdle = idle - lastIdle
            lastTotal = total
            lastIdle = idle
            if (diffTotal <= 0L) 0 else (((diffTotal - diffIdle).toDouble() / diffTotal) * 100).toInt().coerceIn(0, 100)
        } catch (_: Exception) {
            0
        }
    }

    private fun readMemory(): Triple<Double, Double, Int> {
        return try {
            var totalKb = 0L
            var availKb = 0L
            File("/proc/meminfo").forEachLine { line ->
                when {
                    line.startsWith("MemTotal:") -> totalKb = DIGITS_REGEX.find(line)?.value?.toLongOrNull() ?: 0L
                    line.startsWith("MemAvailable:") -> availKb = DIGITS_REGEX.find(line)?.value?.toLongOrNull() ?: 0L
                }
            }
            if (totalKb <= 0L) return Triple(0.0, 0.0, 0)
            val usedKb = (totalKb - availKb).coerceAtLeast(0L)
            val pct = ((usedKb.toDouble() / totalKb) * 100).toInt().coerceIn(0, 100)
            Triple(usedKb / 1_048_576.0, totalKb / 1_048_576.0, pct)
        } catch (_: Exception) {
            Triple(0.0, 0.0, 0)
        }
    }

    private fun readBattery(): Pair<Int?, Boolean> {
        return try {
            val dir = File("/sys/class/power_supply")
            val bat = dir.listFiles()?.firstOrNull { it.name.startsWith("BAT") } ?: return null to false
            val cap = File(bat, "capacity").takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull()
            val status = File(bat, "status").takeIf { it.exists() }?.readText()?.trim().orEmpty()
            cap to status.equals("Charging", ignoreCase = true)
        } catch (_: Exception) {
            null to false
        }
    }

    private fun readUptime(): String {
        return try {
            val secs = File("/proc/uptime").readText().substringBefore(" ").toDouble().toLong()
            val hrs = secs / 3600
            val mins = (secs % 3600) / 60
            "${hrs}h ${mins}m"
        } catch (_: Exception) {
            ""
        }
    }
}

private val MATH_EXPR_REGEX = Regex("^[0-9+\\-*/%^().]+$")

// --- Proper Recursive-Descent Math Evaluator (KRunner + Calculator) ---
fun evaluateMathExpression(raw: String): String {
    val expr = raw.trim().removePrefix("=").replace(" ", "")
    if (expr.isEmpty() || !MATH_EXPR_REGEX.matches(expr)) return ""
    // Class members can mutually recurse; local function declarations cannot refer forward.
    class Parser {
        var pos = 0

        fun peek(): Char? = if (pos < expr.length) expr[pos] else null
        fun eat(): Char = expr[pos++]

        fun parseExpression(): Double {
            var v = parseTerm()
            while (peek() == '+' || peek() == '-') {
                val op = eat()
                val r = parseTerm()
                v = if (op == '+') v + r else v - r
            }
            return v
        }

        fun parseTerm(): Double {
            var v = parsePower()
            while (peek() == '*' || peek() == '/' || peek() == '%') {
                val op = eat()
                val r = parsePower()
                v = when (op) {
                    '*' -> v * r
                    '/' -> if (r == 0.0) Double.NaN else v / r
                    else -> v % r
                }
            }
            return v
        }

        fun parsePower(): Double {
            val base = parseFactor()
            return if (peek() == '^') {
                eat()
                base.pow(parsePower())
            } else base
        }

        fun parseFactor(): Double {
            val c = peek() ?: return Double.NaN
            return when {
                c == '+' -> { eat(); parseFactor() }
                c == '-' -> { eat(); -parseFactor() }
                c == '(' -> {
                    eat()
                    val v = parseExpression()
                    if (peek() == ')') eat()
                    v
                }
                c.isDigit() || c == '.' -> {
                    val start = pos
                    while (peek()?.let { it.isDigit() || it == '.' } == true) eat()
                    expr.substring(start, pos).toDoubleOrNull() ?: Double.NaN
                }
                else -> Double.NaN
            }
        }
    }

    val parser = Parser()

    return try {
        val result = parser.parseExpression()
        if (parser.pos != expr.length || result.isNaN() || result.isInfinite()) ""
        else if (result % 1.0 == 0.0) result.toLong().toString()
        else "%.6f".format(result).trimEnd('0').trimEnd('.')
    } catch (_: Exception) {
        ""
    }
}

// --- KDE Plasma-style System Settings Dialog ---
@Composable
fun SystemSettingsDialog(
    config: TelosDesktopConfig,
    accentSoft: Color,
    onUpdateConfig: (TelosDesktopConfig) -> Unit,
    onStatus: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableStateOf(0) }
    var volume by remember { mutableStateOf(50f) }
    var muted by remember { mutableStateOf(false) }
    var brightness by remember { mutableStateOf<Float?>(null) }
    var displays by remember { mutableStateOf<List<DisplayOutputInfo>>(emptyList()) }
    var gtkThemes by remember { mutableStateOf<List<String>>(emptyList()) }
    var wmThemes by remember { mutableStateOf<List<String>>(emptyList()) }
    var iconThemes by remember { mutableStateOf<List<String>>(emptyList()) }
    var cursorThemes by remember { mutableStateOf<List<String>>(emptyList()) }
    val uiLang = remember(config.uiLanguage) { resolveUiLanguage(config.uiLanguage) }
    val hasPlayer = remember { SystemControls.hasPlayerCtl() }
    val hasKdeConnect = remember { SystemControls.hasKdeConnect() }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val v = SystemControls.getVolumePercent().toFloat()
            val m = SystemControls.isMuted()
            val b = SystemControls.getBrightnessPercent()?.toFloat()
            val d = SystemControls.listDisplays()
            val g = SystemControls.listGtkThemes()
            val w = SystemControls.listWindowThemes()
            val i = SystemControls.listIconThemes()
            val c = SystemControls.listCursorThemes()
            withContext(Dispatchers.Main) {
                volume = v
                muted = m
                brightness = b
                displays = d
                gtkThemes = g
                wmThemes = w
                iconThemes = i
                cursorThemes = c
            }
        }
    }
    val tabs = remember(uiLang) {
        listOf(
            I18n.t(uiLang, "tab_appearance"),
            I18n.t(uiLang, "tab_themes"),
            I18n.t(uiLang, "tab_display"),
            I18n.t(uiLang, "tab_keyboard"),
            I18n.t(uiLang, "tab_audio"),
            I18n.t(uiLang, "tab_desktop"),
            I18n.t(uiLang, "tab_shortcuts"),
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = PlasmaBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.width(820.dp).heightIn(max = 620.dp).border(1.dp, PlasmaBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = accentSoft)
                        Text("Telos System Settings", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = PlasmaText)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = PlasmaMuted) }
                }

                // Navigation Tabs
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tabs.forEachIndexed { idx, label ->
                        Surface(
                            color = if (tab == idx) accentSoft.copy(alpha = 0.22f) else PlasmaCard,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .border(1.dp, if (tab == idx) accentSoft else PlasmaBorder, RoundedCornerShape(8.dp))
                                .clickable { tab = idx }
                        ) {
                            Text(
                                label,
                                fontSize = 11.5.sp,
                                fontWeight = if (tab == idx) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (tab == idx) PlasmaText else PlasmaMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = PlasmaBorder)

                LazyColumn(modifier = Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (tab) {
                        0 -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Accent Color (Fluent / Breeze)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    TELOS_ACCENT_PRESETS.forEach { preset ->
                                        val selected = config.accentId == preset.id
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(Color(preset.softHex))
                                                .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else PlasmaBorder, CircleShape)
                                                .clickable {
                                                    onUpdateConfig(config.copy(accentId = preset.id))
                                                    onStatus("Accent set to ${preset.label}")
                                                }
                                        )
                                    }
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Text("Wallpaper Image & Fit Mode", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Button(onClick = {
                                        val chooser = JFileChooser().apply {
                                            dialogTitle = "Select Wallpaper Image"
                                            fileFilter = FileNameExtensionFilter("Images", "png", "jpg", "jpeg", "webp")
                                        }
                                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                            val p = chooser.selectedFile.absolutePath
                                            val next = config.copy(wallpaperPath = p)
                                            onUpdateConfig(next)
                                            onStatus(SystemControls.applyWallpaper(p, next.wallpaperMode, next.wallpaperColorHex))
                                        }
                                    }) { Text("Choose Image…", fontSize = 12.sp) }
                                    if (config.wallpaperPath.isNotBlank()) {
                                        OutlinedButton(onClick = {
                                            val next = config.copy(wallpaperPath = "")
                                            onUpdateConfig(next)
                                            onStatus(SystemControls.applyWallpaper("", next.wallpaperMode, next.wallpaperColorHex))
                                        }) { Text("Clear", fontSize = 12.sp) }
                                    }
                                    Text(
                                        config.wallpaperPath.ifBlank { "Solid color (${config.wallpaperColorHex})" }.substringAfterLast("/"),
                                        fontSize = 12.sp,
                                        color = PlasmaMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("fill", "fit", "stretch", "center", "tile").forEach { m ->
                                        OutlinedButton(
                                            onClick = {
                                                val next = config.copy(wallpaperMode = m)
                                                onUpdateConfig(next)
                                                onStatus(SystemControls.applyWallpaper(next.wallpaperPath, m, next.wallpaperColorHex))
                                            },
                                            colors = if (config.wallpaperMode == m) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        ) { Text(m.replaceFirstChar { it.uppercase() }, fontSize = 11.5.sp) }
                                    }
                                }
                                Text("Solid Background Color", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = PlasmaText)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    WALLPAPER_COLOR_PRESETS.forEach { (hex, label) ->
                                        val selected = config.wallpaperPath.isBlank() && config.wallpaperColorHex.equals(hex, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(java.lang.Long.parseLong("FF" + hex.removePrefix("#"), 16)))
                                                .border(if (selected) 2.5.dp else 1.dp, if (selected) accentSoft else PlasmaBorder, RoundedCornerShape(8.dp))
                                                .clickable {
                                                    val next = config.copy(wallpaperPath = "", wallpaperColorHex = hex)
                                                    onUpdateConfig(next)
                                                    onStatus(SystemControls.applyWallpaper("", next.wallpaperMode, hex) + " ($label)")
                                                }
                                        )
                                    }
                                }
                            }
                        }
                        1 -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("GTK Application Theme", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                ThemeChipPicker(gtkThemes, config.gtkTheme, accentSoft, "No GTK themes found in /usr/share/themes") { sel ->
                                    onUpdateConfig(config.copy(gtkTheme = sel))
                                }
                                Text("Window Manager Decoration (labwc / Openbox)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                ThemeChipPicker(wmThemes, config.windowTheme, accentSoft, "Using TelosWin11Dark") { sel ->
                                    onUpdateConfig(config.copy(windowTheme = sel))
                                }
                                Text("Icon Theme", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                ThemeChipPicker(iconThemes, config.iconTheme, accentSoft, "No icon themes found in /usr/share/icons") { sel ->
                                    onUpdateConfig(config.copy(iconTheme = sel))
                                }
                                Text("Cursor Theme", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                ThemeChipPicker(cursorThemes, config.cursorTheme, accentSoft, "No cursor themes found") { sel ->
                                    onUpdateConfig(config.copy(cursorTheme = sel))
                                }
                                Text("Cursor Size (${config.cursorSize}px)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(20, 24, 32, 36, 48).forEach { sz ->
                                        OutlinedButton(
                                            onClick = { onUpdateConfig(config.copy(cursorSize = sz)) },
                                            colors = if (config.cursorSize == sz) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        ) { Text("${sz}px", fontSize = 11.5.sp) }
                                    }
                                }
                                Button(onClick = {
                                    onStatus(
                                        SystemControls.applyAppearanceThemes(
                                            config.gtkTheme,
                                            config.windowTheme,
                                            config.iconTheme,
                                            config.cursorTheme,
                                            config.cursorSize,
                                        )
                                    )
                                }) { Text("Apply Themes, Icons & Cursor", fontSize = 12.sp) }
                            }
                        }
                        2 -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Display Resolution & Refresh Rate (wlr-randr)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                if (displays.isEmpty()) {
                                    Text("No wlr-randr outputs detected. Install wlr-randr to select resolution & refresh rate.", fontSize = 12.sp, color = PlasmaMuted)
                                } else {
                                    val activeOut = displays.firstOrNull { it.name == config.displayOutput } ?: displays.first()
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        displays.forEach { d ->
                                            OutlinedButton(
                                                onClick = { onUpdateConfig(config.copy(displayOutput = d.name)) },
                                                colors = if (d.name == activeOut.name) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                            ) { Text("${d.name} (${d.currentResolution})", fontSize = 11.5.sp) }
                                        }
                                    }
                                    val groupedModes = activeOut.modes.take(12)
                                    groupedModes.chunked(3).forEach { rowModes ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            rowModes.forEach { mode ->
                                                val selected = config.displayResolution == mode.resolution && config.displayRefreshHz == mode.refreshHz
                                                OutlinedButton(
                                                    onClick = {
                                                        val next = config.copy(
                                                            displayOutput = activeOut.name,
                                                            displayResolution = mode.resolution,
                                                            displayRefreshHz = mode.refreshHz,
                                                        )
                                                        onUpdateConfig(next)
                                                        onStatus(SystemControls.applyDisplayMode(activeOut.name, mode.resolution, mode.refreshHz, next.displayScale))
                                                    },
                                                    colors = if (selected || mode.current) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                ) { Text(mode.label, fontSize = 11.sp) }
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Text("Display Scale (Wayland / wlr-randr)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(1.0, 1.25, 1.5, 2.0).forEach { scale ->
                                        OutlinedButton(
                                            onClick = {
                                                val next = config.copy(displayScale = scale)
                                                onUpdateConfig(next)
                                                onStatus(SystemControls.applyDisplayMode(next.displayOutput, next.displayResolution, next.displayRefreshHz, scale))
                                            },
                                            colors = if (config.displayScale == scale) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                        ) { Text("${(scale * 100).toInt()}%", fontSize = 12.sp) }
                                    }
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text("Night Light (Plasma Night Color)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                        Text("Warmer screen temperature (${config.nightLightTempK}K)", fontSize = 11.5.sp, color = PlasmaMuted)
                                    }
                                    Switch(
                                        checked = config.nightLightEnabled,
                                        onCheckedChange = { on ->
                                            val next = config.copy(nightLightEnabled = on)
                                            onUpdateConfig(next)
                                            onStatus(SystemControls.applyNightLight(on, next.nightLightTempK))
                                        }
                                    )
                                }
                                Slider(
                                    value = config.nightLightTempK.toFloat(),
                                    onValueChange = { onUpdateConfig(config.copy(nightLightTempK = it.toInt())) },
                                    onValueChangeFinished = {
                                        if (config.nightLightEnabled) {
                                            onStatus(SystemControls.applyNightLight(true, config.nightLightTempK))
                                        }
                                    },
                                    valueRange = 2700f..6500f,
                                )
                            }
                        }
                        3 -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Desktop Language (i18n)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                Text("Default: System Default (OS Locale)", fontSize = 11.5.sp, color = PlasmaMuted)
                                SUPPORTED_UI_LANGUAGES.chunked(4).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        row.forEach { opt ->
                                            val sel = config.uiLanguage == opt.code
                                            OutlinedButton(
                                                onClick = {
                                                    onUpdateConfig(config.copy(uiLanguage = opt.code))
                                                    onStatus("Language set to ${opt.label}")
                                                },
                                                colors = if (sel) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            ) { Text(opt.label, fontSize = 11.sp, maxLines = 1) }
                                        }
                                    }
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Text("Keyboard Layouts (multi-select)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                KEYBOARD_LAYOUT_OPTIONS.chunked(5).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        row.forEach { opt ->
                                            val sel = opt.code in config.keyboardLayouts
                                            OutlinedButton(
                                                onClick = {
                                                    val nextList = if (sel && config.keyboardLayouts.size > 1) {
                                                        config.keyboardLayouts - opt.code
                                                    } else if (!sel) {
                                                        config.keyboardLayouts + opt.code
                                                    } else {
                                                        config.keyboardLayouts
                                                    }
                                                    onUpdateConfig(config.copy(keyboardLayouts = nextList))
                                                },
                                                colors = if (sel) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            ) { Text(opt.code.uppercase(), fontSize = 11.sp) }
                                        }
                                    }
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Text("Language Switch Shortcut", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                KEYBOARD_SWITCH_OPTIONS.chunked(2).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        row.forEach { (optId, label) ->
                                            OutlinedButton(
                                                onClick = { onUpdateConfig(config.copy(keyboardSwitchOption = optId)) },
                                                colors = if (config.keyboardSwitchOption == optId) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            ) { Text(label, fontSize = 11.sp) }
                                        }
                                    }
                                }
                                Text("Euro (€) Symbol Shortcut", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                EURO_SIGN_OPTIONS.chunked(2).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        row.forEach { (optId, label) ->
                                            OutlinedButton(
                                                onClick = { onUpdateConfig(config.copy(euroSignOption = optId)) },
                                                colors = if (config.euroSignOption == optId) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            ) { Text(label, fontSize = 11.sp) }
                                        }
                                    }
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Text("Cursor / Key Repeat Delay: ${config.keyboardRepeatDelayMs} ms", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = PlasmaText)
                                Slider(
                                    value = config.keyboardRepeatDelayMs.toFloat(),
                                    onValueChange = { onUpdateConfig(config.copy(keyboardRepeatDelayMs = it.toInt())) },
                                    valueRange = 150f..1000f,
                                )
                                Text("Cursor / Key Repeat Speed: ${config.keyboardRepeatRate} chars/sec", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = PlasmaText)
                                Slider(
                                    value = config.keyboardRepeatRate.toFloat(),
                                    onValueChange = { onUpdateConfig(config.copy(keyboardRepeatRate = it.toInt())) },
                                    valueRange = 10f..60f,
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("Telos On-Screen Keyboard (OSK)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                        Text("Dock virtual touch keyboard with wtype support for Wayland apps", fontSize = 11.5.sp, color = PlasmaMuted)
                                    }
                                    Switch(checked = config.oskEnabled, onCheckedChange = { onUpdateConfig(config.copy(oskEnabled = it)) })
                                }
                                Button(onClick = {
                                    onStatus(
                                        SystemControls.applyKeyboardSettings(
                                            config.keyboardLayouts,
                                            config.keyboardSwitchOption,
                                            config.euroSignOption,
                                            config.keyboardRepeatDelayMs,
                                            config.keyboardRepeatRate,
                                        )
                                    )
                                }) { Text("Apply Keyboard Settings", fontSize = 12.sp) }
                            }
                        }
                        4 -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Volume: ${volume.toInt()}%", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                    TextButton(onClick = {
                                        SystemControls.toggleMute()
                                        muted = !muted
                                    }) { Text(if (muted) "Unmute" else "Mute", fontSize = 12.sp) }
                                }
                                Slider(
                                    value = volume.coerceIn(0f, 100f),
                                    onValueChange = {
                                        volume = it
                                        SystemControls.setVolumePercent(it.toInt())
                                    },
                                    valueRange = 0f..100f,
                                )
                                if (brightness != null) {
                                    Text("Brightness: ${brightness!!.toInt()}%", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                    Slider(
                                        value = brightness!!,
                                        onValueChange = {
                                            brightness = it
                                            SystemControls.setBrightnessPercent(it.toInt())
                                        },
                                        valueRange = 5f..100f,
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("Do Not Disturb (mako)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                        Text("Silence desktop toast notifications", fontSize = 11.5.sp, color = PlasmaMuted)
                                    }
                                    Switch(
                                        checked = config.dndEnabled,
                                        onCheckedChange = { on ->
                                            onUpdateConfig(config.copy(dndEnabled = on))
                                            onStatus(SystemControls.setDnd(on))
                                        }
                                    )
                                }
                                if (hasPlayer) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { SystemControls.mediaControl("previous") }) { Text("Prev", fontSize = 12.sp) }
                                        OutlinedButton(onClick = { SystemControls.mediaControl("play-pause") }) { Text("Play / Pause", fontSize = 12.sp) }
                                        OutlinedButton(onClick = { SystemControls.mediaControl("next") }) { Text("Next", fontSize = 12.sp) }
                                    }
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Text("Power Profile", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PowerProfile.entries.forEach { p ->
                                        OutlinedButton(
                                            onClick = {
                                                onUpdateConfig(config.copy(powerProfile = p))
                                                val ok = SystemControls.setPowerProfile(p)
                                                onStatus(if (ok) "Power profile: ${p.label}" else "Install power-profiles-daemon to switch profiles")
                                            },
                                            colors = if (config.powerProfile == p) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                        ) { Text(p.label, fontSize = 12.sp) }
                                    }
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { SystemControls.openNetworkSettings() }) { Text("Network Manager", fontSize = 12.sp) }
                                    OutlinedButton(onClick = { SystemControls.openBluetoothSettings() }) { Text("Bluetooth", fontSize = 12.sp) }
                                    if (hasKdeConnect) {
                                        OutlinedButton(onClick = { SystemControls.openKdeConnect() }) { Text("KDE Connect", fontSize = 12.sp) }
                                    }
                                }
                            }
                        }
                        5 -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("Show Desktop Widgets (System Health & Quick Toggles)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                        Text("Compact Plasma-style cards above your app grid", fontSize = 11.5.sp, color = PlasmaMuted)
                                    }
                                    Switch(checked = config.showDesktopWidgets, onCheckedChange = { onUpdateConfig(config.copy(showDesktopWidgets = it)) })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("Clipboard History (Klipper)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                        Text("Keep last 30 copied text items locally", fontSize = 11.5.sp, color = PlasmaMuted)
                                    }
                                    Switch(checked = config.clipboardHistoryEnabled, onCheckedChange = { onUpdateConfig(config.copy(clipboardHistoryEnabled = it)) })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(I18n.t(uiLang, "low_ram"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                        Text("Lower polling frequency (8s vs 3s) for lighter CPU & RAM usage", fontSize = 11.5.sp, color = PlasmaMuted)
                                    }
                                    Switch(checked = config.lowRamMode, onCheckedChange = { onUpdateConfig(config.copy(lowRamMode = it)) })
                                }
                                OutlinedButton(onClick = { onStatus(SystemControls.cleanCachesAndTrimRam()) }) {
                                    Text(I18n.t(uiLang, "ram_trim"), fontSize = 12.sp)
                                }
                                HorizontalDivider(color = PlasmaBorder)
                                Text("Virtual Desktops (${config.virtualDesktopCount})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PlasmaText)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(2, 4, 6, 8).forEach { n ->
                                        OutlinedButton(
                                            onClick = {
                                                onUpdateConfig(config.copy(virtualDesktopCount = n))
                                                SystemControls.updateLabwcDesktopCount(n)
                                                onStatus("Set $n virtual desktops in labwc")
                                            },
                                            colors = if (config.virtualDesktopCount == n) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                                        ) { Text("$n", fontSize = 12.sp) }
                                    }
                                }
                            }
                        }
                        6 -> item {
                            val keys = listOf(
                                "Alt + Shift" to "Switch keyboard layout (Windows default)",
                                "Ctrl + Alt + E / AltGr + E" to "Type Euro (€) symbol (Windows default)",
                                "Win + Left / Right" to "Snap window left / right half",
                                "Win + Up / Down" to "Maximize / restore window",
                                "Win + 1 / 2 / 3 / 4" to "Quarter screen Snap Layouts",
                                "Win + Ctrl + Left / Right" to "Switch virtual desktop",
                                "Alt + Tab" to "Windows 11 / Plasma window switcher",
                                "Win + D" to "Show desktop (minimize all)",
                                "Win + E" to "Open File Manager",
                                "Print" to "Take screenshot to ~/Pictures/Screenshots",
                                "= 2*(14+6)" to "KRunner instant math in search bar",
                                "> htop" to "Run shell command from search bar",
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                keys.forEach { (k, d) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(PlasmaCard).padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(k, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = accentSoft)
                                        Text(d, fontSize = 12.sp, color = PlasmaMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeChipPicker(
    options: List<String>,
    selected: String,
    accentSoft: Color,
    emptyText: String,
    onSelect: (String) -> Unit,
) {
    if (options.isEmpty()) {
        Text(emptyText, fontSize = 11.5.sp, color = PlasmaMuted)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.take(16).chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { name ->
                    OutlinedButton(
                        onClick = { onSelect(name) },
                        colors = if (name == selected) ButtonDefaults.outlinedButtonColors(containerColor = accentSoft.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) { Text(name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

// --- Klipper-style Clipboard History Dialog ---
@Composable
fun ClipboardDialog(
    accentSoft: Color,
    onCopied: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var items by remember { mutableStateOf(ClipboardHistory.pollCurrent()) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = PlasmaBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.width(520.dp).heightIn(max = 500.dp).border(1.dp, PlasmaBorder, RoundedCornerShape(16.dp))) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = accentSoft)
                        Text("Clipboard History (Klipper)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = PlasmaText)
                    }
                    Row {
                        TextButton(onClick = {
                            ClipboardHistory.clear()
                            items = emptyList()
                        }) { Text("Clear", fontSize = 12.sp) }
                        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = PlasmaMuted) }
                    }
                }
                if (items.isEmpty()) {
                    Text("No clipboard entries yet. Copy text in any app.", fontSize = 12.sp, color = PlasmaMuted)
                } else {
                    LazyColumn(modifier = Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(items) { entry ->
                            Surface(
                                color = PlasmaCard,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().border(1.dp, PlasmaBorder, RoundedCornerShape(10.dp)).clickable {
                                    ClipboardHistory.copyToClipboard(entry)
                                    onCopied("Copied back to clipboard")
                                    onDismiss()
                                }
                            ) {
                                Text(entry, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = PlasmaText, modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- Plasma System Monitor Dialog ---
@Composable
fun SystemMonitorDialog(accentSoft: Color, onDismiss: () -> Unit) {
    var stats by remember { mutableStateOf(SystemMonitorReader.read()) }
    LaunchedEffect(Unit) {
        while (true) {
            stats = withContext(Dispatchers.IO) { SystemMonitorReader.read() }
            delay(2000)
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = PlasmaBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.width(480.dp).border(1.dp, PlasmaBorder, RoundedCornerShape(16.dp))) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.MonitorHeart, contentDescription = null, tint = accentSoft)
                        Text("System Monitor", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = PlasmaText)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = PlasmaMuted) }
                }
                MonitorRow("CPU (${stats.cpuCores} cores)", "${stats.cpuPercent}%", stats.cpuPercent / 100f, accentSoft)
                MonitorRow("Memory (RAM)", "${"%.1f".format(stats.ramUsedGb)} / ${"%.1f".format(stats.ramTotalGb)} GB (${stats.ramPercent}%)", stats.ramPercent / 100f, Color(0xFF6CCB5F))
                MonitorRow("Root Disk (/)", "${"%.1f".format(stats.diskUsedGb)} / ${"%.1f".format(stats.diskTotalGb)} GB (${stats.diskPercent}%)", stats.diskPercent / 100f, Color(0xFFFBBF24))
                if (stats.batteryPercent != null) {
                    MonitorRow(
                        if (stats.batteryCharging) "Battery (Charging)" else "Battery",
                        "${stats.batteryPercent}%",
                        stats.batteryPercent!! / 100f,
                        Color(0xFF38BDF8),
                    )
                }
                if (stats.uptimeLabel.isNotBlank()) {
                    Text("Uptime: ${stats.uptimeLabel}", fontSize = 12.sp, color = PlasmaMuted)
                }
            }
        }
    }
}

@Composable
private fun MonitorRow(label: String, value: String, progress: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 12.5.sp, color = PlasmaText)
            Text(value, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = PlasmaMuted)
        }
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = color,
            trackColor = PlasmaCard,
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
        )
    }
}

// --- Spectacle-style Screenshot Dialog ---
@Composable
fun SpectacleDialog(
    accentSoft: Color,
    onCapture: (mode: String, delaySeconds: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = PlasmaBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.width(420.dp).border(1.dp, PlasmaBorder, RoundedCornerShape(16.dp))) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.ScreenshotMonitor, contentDescription = null, tint = accentSoft)
                        Text("Screenshot (Spectacle)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = PlasmaText)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = PlasmaMuted) }
                }
                Text("Captures are saved to ~/Pictures/Screenshots", fontSize = 12.sp, color = PlasmaMuted)
                Button(onClick = { onDismiss(); onCapture("full", 0) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Full Screen (Instant)")
                }
                OutlinedButton(onClick = { onDismiss(); onCapture("region", 0) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Select Region (slurp)")
                }
                OutlinedButton(onClick = { onDismiss(); onCapture("full", 3) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Full Screen (3s Delay)")
                }
            }
        }
    }
}

// --- KDE Plasma Power & Session Dialog ---
@Composable
fun PowerMenuDialog(
    accentSoft: Color,
    onExitSession: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = PlasmaBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.width(420.dp).border(1.dp, PlasmaBorder, RoundedCornerShape(16.dp))) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Session & Power", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PlasmaText)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PowerTile("Lock", Icons.Rounded.Lock, accentSoft, Modifier.weight(1f)) { SystemControls.lockScreen(); onDismiss() }
                    PowerTile("Sleep", Icons.Rounded.Bedtime, Color(0xFF818CF8), Modifier.weight(1f)) { SystemControls.suspendSystem(); onDismiss() }
                    PowerTile("Log Out", Icons.Rounded.Logout, Color(0xFFFBBF24), Modifier.weight(1f)) { onExitSession() }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PowerTile("Restart", Icons.Rounded.RestartAlt, Color(0xFF38BDF8), Modifier.weight(1f)) { SystemControls.rebootSystem(); onDismiss() }
                    PowerTile("Shut Down", Icons.Rounded.PowerSettingsNew, Color(0xFFEF4444), Modifier.weight(1f)) { SystemControls.powerOffSystem(); onDismiss() }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun PowerTile(label: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(PlasmaCard)
            .border(1.dp, PlasmaBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, fontSize = 12.sp, color = PlasmaText)
    }
}

// --- Telos Ultra Control Center & Autostart Manager ---
data class AutostartEntry(
    val fileName: String,
    val displayName: String,
    val enabled: Boolean,
)

object UltraCtlHelper {
    private val HEX_ACCENT_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
    private val ALLOWED_ACTIONS = setOf(
        "game-mode",
        "cycle-power",
        "lock",
        "region-shot",
        "record-screen",
        "record-region",
        "toggle-dnd",
        "toggle-dock",
        "auto-theme",
        "doctor",
    )

    fun isInstalled(): Boolean =
        File("/usr/local/bin/telos-ultra-ctl").canExecute() || SystemControls.hasCommand("telos-ultra-ctl")

    private fun executable(): String {
        val local = File("/usr/local/bin/telos-ultra-ctl")
        return if (local.canExecute()) local.absolutePath else "telos-ultra-ctl"
    }

    fun runAction(action: String): String {
        if (action !in ALLOWED_ACTIONS) return "Blocked unknown action."
        return exec(listOf(executable(), action), timeoutSec = 8)
    }

    fun applyAccent(hex: String): String {
        if (!HEX_ACCENT_REGEX.matches(hex)) return "Invalid accent color (use #RRGGBB)."
        return exec(listOf(executable(), "apply-accent", hex), timeoutSec = 6)
    }

    private fun exec(args: List<String>, timeoutSec: Long): String {
        return try {
            val proc = ProcessBuilder(args).redirectErrorStream(true).start()
            val finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return "Timed out waiting for ${args.getOrNull(1) ?: "command"}."
            }
            val out = proc.inputStream.bufferedReader().readText().trim()
            if (out.isNotEmpty()) out else "Done: ${args.getOrNull(1) ?: "ok"}"
        } catch (e: Exception) {
            "Could not run telos-ultra-ctl: ${e.message ?: "missing helper"}"
        }
    }
}

object AutostartManager {
    private fun autostartDir(): File = File(System.getProperty("user.home"), ".config/autostart")

    fun listEntries(): List<AutostartEntry> {
        val dir = autostartDir()
        if (!dir.isDirectory) return emptyList()
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".desktop") } ?: return emptyList()
        return files.sortedBy { it.name.lowercase() }.mapNotNull { file ->
            try {
                val lines = file.readLines()
                val name = lines.firstOrNull { it.startsWith("Name=") }?.substringAfter("Name=")?.trim()
                    ?.ifBlank { file.nameWithoutExtension } ?: file.nameWithoutExtension
                val hiddenLine = lines.firstOrNull { it.startsWith("Hidden=") }?.substringAfter("Hidden=")?.trim()
                val enabled = !hiddenLine.equals("true", ignoreCase = true)
                AutostartEntry(file.name, name, enabled)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun setEnabled(fileName: String, enabled: Boolean): Boolean {
        if (!fileName.endsWith(".desktop") || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) {
            return false
        }
        val base = autostartDir().canonicalFile
        val target = File(base, fileName).canonicalFile
        if (!target.path.startsWith(base.path + File.separator) || !target.isFile) return false
        return try {
            val lines = target.readLines().toMutableList()
            val idx = lines.indexOfFirst { it.startsWith("Hidden=") }
            val newLine = "Hidden=${if (enabled) "false" else "true"}"
            if (idx >= 0) {
                lines[idx] = newLine
            } else {
                val entryIdx = lines.indexOfFirst { it.trim() == "[Desktop Entry]" }
                if (entryIdx >= 0) lines.add(entryIdx + 1, newLine) else lines.add(newLine)
            }
            target.writeText(lines.joinToString("\n") + "\n")
            true
        } catch (_: Exception) {
            false
        }
    }
}

@Composable
fun UltraControlCenterDialog(
    accentSoft: Color,
    onStatus: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(0) }
    var outputText by remember { mutableStateOf("Quick toggles powered by telos-ultra-ctl") }
    var autostartItems by remember { mutableStateOf<List<AutostartEntry>>(emptyList()) }
    val swatches = remember {
        listOf("#60CDFF", "#818CF8", "#34D399", "#F59E0B", "#F472B6", "#38BDF8")
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 1) {
            autostartItems = withContext(Dispatchers.IO) { AutostartManager.listEntries() }
        }
    }

    fun trigger(action: String) {
        scope.launch {
            outputText = "Running $action..."
            val res = withContext(Dispatchers.IO) { UltraCtlHelper.runAction(action) }
            outputText = res
            onStatus(res.lineSequence().firstOrNull() ?: res)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = PlasmaBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .width(560.dp)
                .heightIn(max = 580.dp)
                .border(1.dp, PlasmaBorder, RoundedCornerShape(16.dp)),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.DashboardCustomize, contentDescription = null, tint = accentSoft, modifier = Modifier.size(20.dp))
                        Text("Telos Ultra Control Center", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PlasmaText)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = PlasmaMuted)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("Quick Controls", fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("Autostart Manager", fontSize = 12.sp) },
                    )
                }

                if (activeTab == 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PowerTile("Dock Style", Icons.Rounded.WebAsset, accentSoft, Modifier.weight(1f)) { trigger("toggle-dock") }
                        PowerTile("Game Mode", Icons.Rounded.SportsEsports, Color(0xFF34D399), Modifier.weight(1f)) { trigger("game-mode") }
                        PowerTile("Power Mode", Icons.Rounded.Bolt, Color(0xFFFBBF24), Modifier.weight(1f)) { trigger("cycle-power") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PowerTile("DND Toggle", Icons.Rounded.NotificationsOff, Color(0xFFF472B6), Modifier.weight(1f)) { trigger("toggle-dnd") }
                        PowerTile("Auto Theme", Icons.Rounded.BrightnessAuto, Color(0xFF818CF8), Modifier.weight(1f)) { trigger("auto-theme") }
                        PowerTile("Region Shot", Icons.Rounded.Crop, Color(0xFF38BDF8), Modifier.weight(1f)) { trigger("region-shot") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PowerTile("Record Full", Icons.Rounded.Videocam, Color(0xFFEF4444), Modifier.weight(1f)) { trigger("record-screen") }
                        PowerTile("Record Area", Icons.Rounded.FiberManualRecord, Color(0xFFFB7185), Modifier.weight(1f)) { trigger("record-region") }
                        PowerTile("Lock Screen", Icons.Rounded.Lock, accentSoft, Modifier.weight(1f)) { trigger("lock"); onDismiss() }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Accent Color (Waybar / Mako / Fuzzel):", fontSize = 12.sp, color = PlasmaMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            swatches.forEach { hex ->
                                val col = Color(java.lang.Long.parseLong("FF" + hex.removePrefix("#"), 16))
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                        .clickable {
                                            scope.launch {
                                                val res = withContext(Dispatchers.IO) { UltraCtlHelper.applyAccent(hex) }
                                                outputText = res
                                                onStatus("Accent applied: $hex")
                                            }
                                        },
                                )
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { trigger("doctor") },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("System Doctor (Check Packages)", fontSize = 12.sp)
                        }
                    }

                    Surface(
                        color = PlasmaCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp, max = 120.dp).border(1.dp, PlasmaBorder, RoundedCornerShape(10.dp)),
                    ) {
                        LazyColumn(modifier = Modifier.padding(10.dp)) {
                            item {
                                Text(outputText, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = PlasmaMuted)
                            }
                        }
                    }
                } else {
                    Text(
                        "Toggle startup apps in ~/.config/autostart (uses Hidden=true, never deletes files).",
                        fontSize = 11.5.sp,
                        color = PlasmaMuted,
                    )
                    if (autostartItems.isEmpty()) {
                        Surface(
                            color = PlasmaCard,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, PlasmaBorder, RoundedCornerShape(10.dp)),
                        ) {
                            Text(
                                "No custom .desktop files in ~/.config/autostart yet.",
                                fontSize = 12.sp,
                                color = PlasmaMuted,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(autostartItems, key = { it.fileName }) { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(PlasmaCard)
                                        .border(1.dp, PlasmaBorder, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.displayName, fontSize = 13.sp, color = PlasmaText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(entry.fileName, fontSize = 10.5.sp, color = PlasmaMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Switch(
                                        checked = entry.enabled,
                                        onCheckedChange = { checked ->
                                            scope.launch {
                                                val ok = withContext(Dispatchers.IO) { AutostartManager.setEnabled(entry.fileName, checked) }
                                                if (ok) {
                                                    autostartItems = withContext(Dispatchers.IO) { AutostartManager.listEntries() }
                                                    onStatus("${entry.displayName}: ${if (checked) "enabled" else "disabled"} on login")
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

