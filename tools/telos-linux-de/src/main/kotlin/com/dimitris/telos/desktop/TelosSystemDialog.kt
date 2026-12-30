package com.dimitris.telos.desktop

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

private val SysBg = Color(0xFF161922)
private val SysPanel = Color(0xFF1D212D)
private val SysCard = Color(0xFF242937)
private val SysBorder = Color(0xFF343B4E)
private val SysText = Color(0xFFF3F4F6)
private val SysMuted = Color(0xFFA6B0C3)
private val SysCyan = Color(0xFF60CDFF)
private val SysEmerald = Color(0xFF6CCB5F)
private val SysAmber = Color(0xFFFBBF24)
private val SysViolet = Color(0xFFA78BFA)
private val SysRose = Color(0xFFFB7185)

enum class TweakCategory(val label: String, val icon: ImageVector, val color: Color) {
    SPEED("Speed & CPU", Icons.Rounded.Speed, SysCyan),
    POWER("Power Mgmt", Icons.Rounded.Bolt, SysAmber),
    RAM("RAM & Swap", Icons.Rounded.Memory, SysEmerald),
    NETWORK("Network Stack", Icons.Rounded.Hub, SysViolet),
    IO("Disk I/O", Icons.Rounded.Storage, Color(0xFF38BDF8)),
    FS("Filesystem & Limits", Icons.Rounded.FolderSpecial, SysRose),
}

data class BlockDeviceInfo(
    val name: String,
    val isRotational: Boolean,
    val sizeGb: Double,
    val currentScheduler: String,
    val availableSchedulers: List<String>,
    val readAheadKb: Int,
) {
    val mediaType: String get() = when {
        name.startsWith("nvme") -> "NVMe"
        isRotational -> "HDD"
        else -> "SSD"
    }
    val recommendedScheduler: String get() = when {
        name.startsWith("nvme") -> availableSchedulers.firstOrNull { it == "none" || it == "kyber" } ?: currentScheduler
        isRotational -> availableSchedulers.firstOrNull { it == "bfq" || it == "mq-deadline" } ?: currentScheduler
        else -> availableSchedulers.firstOrNull { it == "kyber" || it == "mq-deadline" || it == "none" } ?: currentScheduler
    }
}

data class SysInfoSnapshot(
    val distro: String = "Linux",
    val kernel: String = "",
    val arch: String = "",
    val hostname: String = "",
    val cpuModel: String = "",
    val cpuCores: Int = 1,
    val gpuModel: String = "",
    val ramTotalGb: Double = 0.0,
    val ramUsedGb: Double = 0.0,
    val ramCacheGb: Double = 0.0,
    val ramPercent: Int = 0,
    val swapTotalGb: Double = 0.0,
    val swapUsedGb: Double = 0.0,
    val hasZram: Boolean = false,
    val hasBattery: Boolean = false,
    val batteryPercent: Int? = null,
    val batteryCharging: Boolean = false,
    val cpuGovernors: List<String> = emptyList(),
    val activeGovernor: String = "",
    val hasPowerProfiles: Boolean = false,
    val tcpAlgorithms: List<String> = emptyList(),
    val activeTcp: String = "",
    val thpModes: List<String> = emptyList(),
    val activeThp: String = "",
    val aspmModes: List<String> = emptyList(),
    val activeAspm: String = "",
    val mountedFsTypes: List<String> = emptyList(),
    val blockDevices: List<BlockDeviceInfo> = emptyList(),
    val hasFstrim: Boolean = false,
    val hasSysctl: Boolean = false,
    val hasPkexec: Boolean = false,
    val supportedSysctlKeys: Set<String> = emptySet(),
    val currentSysctl: Map<String, String> = emptyMap(),
)

data class LiveTelemetry(
    val cpuPct: Int = 0,
    val ramPct: Int = 0,
    val ramUsedGb: Double = 0.0,
    val ramCacheGb: Double = 0.0,
    val ramTotalGb: Double = 0.0,
    val swapUsedGb: Double = 0.0,
    val swapTotalGb: Double = 0.0,
    val diskReadMbS: Float = 0f,
    val diskWriteMbS: Float = 0f,
    val netRxKbS: Float = 0f,
    val netTxKbS: Float = 0f,
    val loadAvg1m: String = "0.00",
    val uptime: String = "",
    val cpuTempC: Int? = null,
)

data class KernelTweakSpec(
    val key: String,
    val label: String,
    val description: String,
    val category: TweakCategory,
    val options: List<String>,
    val recommended: (SysInfoSnapshot) -> String,
    val requiresBattery: Boolean = false,
    val isSysctl: Boolean = true,
)

object LinuxSystemEngine {
    private val WS_REGEX = Regex("\\s+")
    private val DIGITS_REGEX = Regex("\\d+")
    private val SAFE_VAL_REGEX = Regex("^[a-zA-Z0-9_.-]{1,32}$")
    private val TWEAKS_CONF_PATH = "/etc/sysctl.d/99-telos-tweaks.conf"

    private var prevCpuTotal = 0L
    private var prevCpuIdle = 0L
    private var prevDiskReadSectors = 0L
    private var prevDiskWriteSectors = 0L
    private var prevNetRxBytes = 0L
    private var prevNetTxBytes = 0L
    private var prevSampleNs = 0L

    val ALL_TWEAKS: List<KernelTweakSpec> = listOf(
        // Speed & CPU
        KernelTweakSpec(
            key = "kernel.sched_autogroup_enabled",
            label = "Scheduler Autogroup",
            description = "Improves interactive desktop responsiveness under heavy compiles or multitasking.",
            category = TweakCategory.SPEED,
            options = listOf("1", "0"),
            recommended = { "1" },
        ),
        KernelTweakSpec(
            key = "kernel.nmi_watchdog",
            label = "NMI Watchdog",
            description = "Disable (0) to reduce timer interrupts, latency jitter, and laptop power draw.",
            category = TweakCategory.SPEED,
            options = listOf("0", "1"),
            recommended = { "0" },
        ),
        // Power Management
        KernelTweakSpec(
            key = "vm.laptop_mode",
            label = "Laptop Mode",
            description = "Batches disk writes to save battery life on portable Linux systems.",
            category = TweakCategory.POWER,
            options = listOf("0", "5"),
            recommended = { if (it.hasBattery) "5" else "0" },
            requiresBattery = true,
        ),
        KernelTweakSpec(
            key = "vm.dirty_writeback_centisecs",
            label = "Dirty Writeback Interval",
            description = "How often kernel flushes dirty pages (1500 = 15s saves SSD writes & battery).",
            category = TweakCategory.POWER,
            options = listOf("500", "1000", "1500"),
            recommended = { if (it.hasBattery) "1500" else "500" },
        ),
        // RAM & Swap / ZRAM
        KernelTweakSpec(
            key = "vm.swappiness",
            label = "Swappiness",
            description = "Auto-tuned for your RAM & ZRAM: higher with ZRAM (60–100), lower without (10).",
            category = TweakCategory.RAM,
            options = listOf("10", "20", "60", "100"),
            recommended = { if (it.hasZram) "100" else if (it.ramTotalGb >= 12.0) "10" else "20" },
        ),
        KernelTweakSpec(
            key = "vm.vfs_cache_pressure",
            label = "VFS Cache Pressure",
            description = "Lower value (50) keeps directory/inode metadata cached for snappier file browsing.",
            category = TweakCategory.RAM,
            options = listOf("50", "100"),
            recommended = { if (it.ramTotalGb >= 8.0) "50" else "100" },
        ),
        KernelTweakSpec(
            key = "vm.page-cluster",
            label = "Swap Page Cluster",
            description = "Set to 0 when ZRAM is active to eliminate unnecessary read-ahead latency.",
            category = TweakCategory.RAM,
            options = listOf("0", "1", "3"),
            recommended = { if (it.hasZram) "0" else "3" },
        ),
        KernelTweakSpec(
            key = "vm.dirty_ratio",
            label = "Dirty Ratio (%)",
            description = "Max RAM % for pending writes before blocking processes.",
            category = TweakCategory.RAM,
            options = listOf("5", "10", "20"),
            recommended = { if (it.ramTotalGb >= 16.0) "10" else "20" },
        ),
        KernelTweakSpec(
            key = "vm.dirty_background_ratio",
            label = "Dirty Background Ratio (%)",
            description = "Starts flushing writes early to avoid UI micro-stutters.",
            category = TweakCategory.RAM,
            options = listOf("3", "5", "10"),
            recommended = { "5" },
        ),
        // Network Stack
        KernelTweakSpec(
            key = "net.ipv4.tcp_congestion_control",
            label = "TCP Congestion Control",
            description = "Only lists algorithms built into your running kernel (BBR recommended when available).",
            category = TweakCategory.NETWORK,
            options = emptyList(), // Populated dynamically from tcpAlgorithms
            recommended = { if ("bbr" in it.tcpAlgorithms) "bbr" else it.activeTcp.ifBlank { "cubic" } },
        ),
        KernelTweakSpec(
            key = "net.core.default_qdisc",
            label = "Packet Queue Discipline (qdisc)",
            description = "Pair fq with BBR, or fq_codel/cake for low bufferbloat latency.",
            category = TweakCategory.NETWORK,
            options = listOf("fq", "fq_codel", "cake"),
            recommended = { if ("bbr" in it.tcpAlgorithms) "fq" else "fq_codel" },
        ),
        KernelTweakSpec(
            key = "net.ipv4.tcp_fastopen",
            label = "TCP Fast Open",
            description = "Reduces connection handshake round-trips (3 = client + server).",
            category = TweakCategory.NETWORK,
            options = listOf("0", "1", "3"),
            recommended = { "3" },
        ),
        KernelTweakSpec(
            key = "net.ipv4.tcp_mtu_probing",
            label = "TCP MTU Probing",
            description = "Avoids black-holed packets on VPNs and mixed-MTU links.",
            category = TweakCategory.NETWORK,
            options = listOf("0", "1"),
            recommended = { "1" },
        ),
        KernelTweakSpec(
            key = "net.ipv4.tcp_tw_reuse",
            label = "TCP TIME_WAIT Reuse",
            description = "Reuses idle sockets faster under heavy HTTP/API multitasking.",
            category = TweakCategory.NETWORK,
            options = listOf("0", "1", "2"),
            recommended = { "1" },
        ),
        KernelTweakSpec(
            key = "net.core.rmem_max",
            label = "Max RX Socket Buffer",
            description = "16 MB buffer improves high-bandwidth fiber and LAN downloads.",
            category = TweakCategory.NETWORK,
            options = listOf("212992", "4194304", "16777216"),
            recommended = { if (it.ramTotalGb >= 8.0) "16777216" else "4194304" },
        ),
        KernelTweakSpec(
            key = "net.core.wmem_max",
            label = "Max TX Socket Buffer",
            description = "16 MB buffer improves high-speed uploads and local file sharing.",
            category = TweakCategory.NETWORK,
            options = listOf("212992", "4194304", "16777216"),
            recommended = { if (it.ramTotalGb >= 8.0) "16777216" else "4194304" },
        ),
        // Filesystem & Limits
        KernelTweakSpec(
            key = "fs.inotify.max_user_watches",
            label = "Inotify Max User Watches",
            description = "Prevents watcher exhaustion in IDEs, Gradle, Node, and file sync tools.",
            category = TweakCategory.FS,
            options = listOf("65536", "262144", "524288"),
            recommended = { "524288" },
        ),
        KernelTweakSpec(
            key = "fs.file-max",
            label = "System File Descriptor Limit",
            description = "Raises max concurrent open files for heavy multitasking & containers.",
            category = TweakCategory.FS,
            options = listOf("262144", "1048576", "2097152"),
            recommended = { "2097152" },
        ),
    )

    private fun sysctlProcFile(key: String): File =
        File("/proc/sys", key.replace('.', '/'))

    private fun readSysctl(key: String): String? {
        return try {
            val f = sysctlProcFile(key)
            if (f.exists() && f.canRead()) f.readText().trim().replace(WS_REGEX, " ") else null
        } catch (_: Exception) {
            null
        }
    }

    fun probeCapabilities(): SysInfoSnapshot {
        val (distro, _) = readDistro()
        val kernel = try {
            File("/proc/sys/kernel/osrelease").readText().trim()
        } catch (_: Exception) {
            System.getProperty("os.version").orEmpty()
        }
        val hostname = try {
            File("/etc/hostname").readText().trim()
        } catch (_: Exception) { "" }
        val cpuModel = readCpuModel()
        val gpuModel = readGpuModel()
        val mem = readMemDetail()
        val hasZram = try {
            File("/proc/swaps").takeIf { it.exists() }?.readText()?.contains("zram") == true
        } catch (_: Exception) { false }
        val bat = readBattery()
        val govs = readTokenFile("/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors")
        val activeGov = readLineOrEmpty("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor")
        val tcpAlgs = readTokenFile("/proc/sys/net/ipv4/tcp_available_congestion_control")
        val activeTcp = readLineOrEmpty("/proc/sys/net/ipv4/tcp_congestion_control")
        val (thpModes, activeThp) = readBracketedModes("/sys/kernel/mm/transparent_hugepage/enabled")
        val (aspmModes, activeAspm) = readBracketedModes("/sys/module/pcie_aspm/parameters/policy")
        val fsTypes = readMountedFsTypes()
        val drives = readBlockDevices()

        val supportedKeys = LinkedHashSet<String>()
        val currentMap = LinkedHashMap<String, String>()
        for (spec in ALL_TWEAKS) {
            val v = readSysctl(spec.key)
            if (v != null) {
                supportedKeys.add(spec.key)
                currentMap[spec.key] = v
            }
        }

        return SysInfoSnapshot(
            distro = distro,
            kernel = kernel,
            arch = System.getProperty("os.arch").orEmpty(),
            hostname = hostname,
            cpuModel = cpuModel,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            gpuModel = gpuModel,
            ramTotalGb = mem.totalGb,
            ramUsedGb = mem.usedGb,
            ramCacheGb = mem.cacheGb,
            ramPercent = mem.pct,
            swapTotalGb = mem.swapTotalGb,
            swapUsedGb = mem.swapUsedGb,
            hasZram = hasZram,
            hasBattery = bat.first != null,
            batteryPercent = bat.first,
            batteryCharging = bat.second,
            cpuGovernors = govs,
            activeGovernor = activeGov,
            hasPowerProfiles = AndroidRuntimeManager.commandExists("powerprofilesctl"),
            tcpAlgorithms = tcpAlgs,
            activeTcp = activeTcp,
            thpModes = thpModes,
            activeThp = activeThp,
            aspmModes = aspmModes,
            activeAspm = activeAspm,
            mountedFsTypes = fsTypes,
            blockDevices = drives,
            hasFstrim = AndroidRuntimeManager.commandExists("fstrim"),
            hasSysctl = AndroidRuntimeManager.commandExists("sysctl"),
            hasPkexec = AndroidRuntimeManager.commandExists("pkexec"),
            supportedSysctlKeys = supportedKeys,
            currentSysctl = currentMap,
        )
    }

    fun availableTweaksFor(info: SysInfoSnapshot): List<KernelTweakSpec> {
        return ALL_TWEAKS.filter { spec ->
            spec.key in info.supportedSysctlKeys &&
                (!spec.requiresBattery || info.hasBattery) &&
                (spec.key != "net.ipv4.tcp_congestion_control" || info.tcpAlgorithms.isNotEmpty())
        }
    }

    fun buildProfileValues(info: SysInfoSnapshot, profileId: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (spec in availableTweaksFor(info)) {
            val v = when (profileId) {
                "gaming" -> when (spec.key) {
                    "kernel.sched_autogroup_enabled" -> "1"
                    "kernel.nmi_watchdog" -> "0"
                    "vm.swappiness" -> if (info.hasZram) "60" else "10"
                    "vm.vfs_cache_pressure" -> "50"
                    "vm.dirty_ratio" -> "10"
                    "vm.dirty_background_ratio" -> "3"
                    "vm.page-cluster" -> if (info.hasZram) "0" else "1"
                    "net.ipv4.tcp_congestion_control" -> if ("bbr" in info.tcpAlgorithms) "bbr" else info.activeTcp
                    "net.core.default_qdisc" -> if ("bbr" in info.tcpAlgorithms) "fq" else "fq_codel"
                    "net.ipv4.tcp_fastopen" -> "3"
                    "net.ipv4.tcp_mtu_probing" -> "1"
                    "net.core.rmem_max", "net.core.wmem_max" -> "16777216"
                    else -> spec.recommended(info)
                }
                "battery" -> when (spec.key) {
                    "kernel.nmi_watchdog" -> "0"
                    "vm.laptop_mode" -> "5"
                    "vm.dirty_writeback_centisecs" -> "1500"
                    "vm.swappiness" -> if (info.hasZram) "80" else "20"
                    "vm.dirty_ratio" -> "20"
                    "vm.dirty_background_ratio" -> "10"
                    else -> spec.recommended(info)
                }
                "dev" -> when (spec.key) {
                    "fs.inotify.max_user_watches" -> "524288"
                    "fs.file-max" -> "2097152"
                    "vm.vfs_cache_pressure" -> "50"
                    "vm.swappiness" -> if (info.hasZram) "100" else "10"
                    "net.ipv4.tcp_congestion_control" -> if ("bbr" in info.tcpAlgorithms) "bbr" else info.activeTcp
                    "net.core.rmem_max", "net.core.wmem_max" -> "16777216"
                    else -> spec.recommended(info)
                }
                else -> spec.recommended(info)
            }
            if (v.isNotBlank() && SAFE_VAL_REGEX.matches(v)) {
                map[spec.key] = v
            }
        }
        return map
    }

    fun generateApplyScript(
        info: SysInfoSnapshot,
        sysctlValues: Map<String, String>,
        governor: String?,
        thpMode: String?,
        schedulerChoices: Map<String, String>,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("#!/bin/sh")
        sb.appendLine("set -e")
        val safeSysctl = sysctlValues.filter { (k, v) ->
            k in info.supportedSysctlKeys && SAFE_VAL_REGEX.matches(v)
        }
        if (safeSysctl.isNotEmpty()) {
            sb.appendLine("cat <<'EOF' > $TWEAKS_CONF_PATH")
            sb.appendLine("# Generated by Telos Desktop (adapted to ${info.distro} / kernel ${info.kernel})")
            safeSysctl.forEach { (k, v) -> sb.appendLine("$k = $v") }
            sb.appendLine("EOF")
            sb.appendLine("sysctl -p $TWEAKS_CONF_PATH")
        }
        if (!governor.isNullOrBlank() && governor in info.cpuGovernors) {
            sb.appendLine("for g in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do [ -w \"\$g\" ] && echo '$governor' > \"\$g\"; done")
        }
        if (!thpMode.isNullOrBlank() && thpMode in info.thpModes) {
            sb.appendLine("[ -w /sys/kernel/mm/transparent_hugepage/enabled ] && echo '$thpMode' > /sys/kernel/mm/transparent_hugepage/enabled")
        }
        val devMap = info.blockDevices.associateBy { it.name }
        schedulerChoices.forEach { (dev, sched) ->
            val d = devMap[dev]
            if (d != null && sched in d.availableSchedulers) {
                sb.appendLine("[ -w /sys/block/$dev/queue/scheduler ] && echo '$sched' > /sys/block/$dev/queue/scheduler")
            }
        }
        return sb.toString()
    }

    fun applyScriptPrivileged(script: String): Pair<Boolean, String> {
        if (!AndroidRuntimeManager.commandExists("pkexec")) {
            return false to "pkexec not installed — copy the script from Preview and run as root."
        }
        return try {
            val tmp = File.createTempFile("telos-tweaks-", ".sh")
            tmp.writeText(script)
            tmp.setReadable(true, false)
            val p = ProcessBuilder("pkexec", "sh", tmp.absolutePath).redirectErrorStream(true).start()
            val finished = p.waitFor(25, TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                tmp.delete()
                return false to "Timed out waiting for authentication / sysctl apply."
            }
            val out = p.inputStream.bufferedReader().use { it.readText().trim() }
            tmp.delete()
            if (p.exitValue() == 0) {
                true to "Applied kernel tweaks & persisted $TWEAKS_CONF_PATH"
            } else {
                false to (out.lineSequence().lastOrNull().orEmpty().ifBlank { "Cancelled or denied (${p.exitValue()})" })
            }
        } catch (e: Exception) {
            false to "Apply failed: ${e.message}"
        }
    }

    fun revertAllTweaks(): Pair<Boolean, String> {
        if (!AndroidRuntimeManager.commandExists("pkexec")) {
            return false to "pkexec not installed — remove $TWEAKS_CONF_PATH as root."
        }
        val res = AndroidRuntimeManager.runCaptureWithTimeout(
            listOf("pkexec", "sh", "-c", "rm -f $TWEAKS_CONF_PATH && sysctl --system >/dev/null 2>&1 || true"),
            timeoutSeconds = 20,
        ) ?: return false to "Revert timed out or cancelled."
        return if (res.first == 0) true to "Reverted $TWEAKS_CONF_PATH to system defaults" else false to "Revert cancelled"
    }

    fun dropCachesPrivileged(): Pair<Boolean, String> {
        if (!AndroidRuntimeManager.commandExists("pkexec")) {
            return false to "pkexec required for kernel drop_caches"
        }
        val res = AndroidRuntimeManager.runCaptureWithTimeout(
            listOf("pkexec", "sh", "-c", "sync && echo 1 > /proc/sys/vm/drop_caches && echo 1 > /proc/sys/vm/compact_memory 2>/dev/null || true"),
            timeoutSeconds = 15,
        ) ?: return false to "Cache drop cancelled or timed out"
        return if (res.first == 0) true to "Kernel page cache dropped & RAM compacted" else false to "Cancelled"
    }

    fun runFsTrimPrivileged(): Pair<Boolean, String> {
        if (!AndroidRuntimeManager.commandExists("pkexec") || !AndroidRuntimeManager.commandExists("fstrim")) {
            return false to "fstrim / pkexec unavailable"
        }
        val res = AndroidRuntimeManager.runCaptureWithTimeout(
            listOf("pkexec", "fstrim", "-av"),
            timeoutSeconds = 40,
        ) ?: return false to "TRIM cancelled or timed out"
        return if (res.first == 0) {
            true to (res.second.lineSequence().firstOrNull().orEmpty().ifBlank { "SSD TRIM complete" })
        } else {
            false to "TRIM cancelled or failed"
        }
    }

    fun sampleTelemetry(): LiveTelemetry {
        val nowNs = System.nanoTime()
        val dtSec = if (prevSampleNs > 0L) ((nowNs - prevSampleNs) / 1_000_000_000.0).coerceAtLeast(0.25) else 1.0
        prevSampleNs = nowNs

        val cpuPct = readCpuPct()
        val mem = readMemDetail()
        val (rSec, wSec) = readDiskSectors()
        val readMbS = if (prevDiskReadSectors > 0L) (((rSec - prevDiskReadSectors).coerceAtLeast(0L) * 512.0) / 1_048_576.0 / dtSec).toFloat() else 0f
        val writeMbS = if (prevDiskWriteSectors > 0L) (((wSec - prevDiskWriteSectors).coerceAtLeast(0L) * 512.0) / 1_048_576.0 / dtSec).toFloat() else 0f
        prevDiskReadSectors = rSec
        prevDiskWriteSectors = wSec

        val (rxB, txB) = readNetTotals()
        val rxKbS = if (prevNetRxBytes > 0L) (((rxB - prevNetRxBytes).coerceAtLeast(0L)) / 1024.0 / dtSec).toFloat() else 0f
        val txKbS = if (prevNetTxBytes > 0L) (((txB - prevNetTxBytes).coerceAtLeast(0L)) / 1024.0 / dtSec).toFloat() else 0f
        prevNetRxBytes = rxB
        prevNetTxBytes = txB

        val load1m = try { File("/proc/loadavg").readText().substringBefore(" ").trim() } catch (_: Exception) { "0.00" }
        val uptime = try {
            val s = File("/proc/uptime").readText().substringBefore(" ").toDouble().toLong()
            "${s / 3600}h ${(s % 3600) / 60}m"
        } catch (_: Exception) { "" }

        return LiveTelemetry(
            cpuPct = cpuPct,
            ramPct = mem.pct,
            ramUsedGb = mem.usedGb,
            ramCacheGb = mem.cacheGb,
            ramTotalGb = mem.totalGb,
            swapUsedGb = mem.swapUsedGb,
            swapTotalGb = mem.swapTotalGb,
            diskReadMbS = readMbS,
            diskWriteMbS = writeMbS,
            netRxKbS = rxKbS,
            netTxKbS = txKbS,
            loadAvg1m = load1m,
            uptime = uptime,
            cpuTempC = readCpuTempC(),
        )
    }

    private data class MemDetail(val totalGb: Double, val usedGb: Double, val cacheGb: Double, val pct: Int, val swapTotalGb: Double, val swapUsedGb: Double)

    private fun readMemDetail(): MemDetail {
        return try {
            var totalKb = 0L; var availKb = 0L; var buffersKb = 0L; var cachedKb = 0L; var swapTotalKb = 0L; var swapFreeKb = 0L
            File("/proc/meminfo").forEachLine { line ->
                val num = DIGITS_REGEX.find(line)?.value?.toLongOrNull() ?: 0L
                when {
                    line.startsWith("MemTotal:") -> totalKb = num
                    line.startsWith("MemAvailable:") -> availKb = num
                    line.startsWith("Buffers:") -> buffersKb = num
                    line.startsWith("Cached:") -> cachedKb = num
                    line.startsWith("SwapTotal:") -> swapTotalKb = num
                    line.startsWith("SwapFree:") -> swapFreeKb = num
                }
            }
            val usedKb = (totalKb - availKb).coerceAtLeast(0L)
            val pct = if (totalKb > 0L) ((usedKb.toDouble() / totalKb) * 100).toInt().coerceIn(0, 100) else 0
            MemDetail(
                totalGb = totalKb / 1_048_576.0,
                usedGb = usedKb / 1_048_576.0,
                cacheGb = (buffersKb + cachedKb) / 1_048_576.0,
                pct = pct,
                swapTotalGb = swapTotalKb / 1_048_576.0,
                swapUsedGb = (swapTotalKb - swapFreeKb).coerceAtLeast(0L) / 1_048_576.0,
            )
        } catch (_: Exception) {
            MemDetail(0.0, 0.0, 0.0, 0, 0.0, 0.0)
        }
    }

    private fun readCpuPct(): Int {
        return try {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() } ?: return 0
            val p = line.trim().split(WS_REGEX).drop(1).mapNotNull { it.toLongOrNull() }
            if (p.size < 4) return 0
            val idle = p[3] + (p.getOrNull(4) ?: 0L)
            val total = p.sum()
            val dt = total - prevCpuTotal
            val di = idle - prevCpuIdle
            prevCpuTotal = total
            prevCpuIdle = idle
            if (dt <= 0L) 0 else (((dt - di).toDouble() / dt) * 100).toInt().coerceIn(0, 100)
        } catch (_: Exception) { 0 }
    }

    private fun readDiskSectors(): Pair<Long, Long> {
        var r = 0L; var w = 0L
        try {
            File("/proc/diskstats").forEachLine { line ->
                val parts = line.trim().split(WS_REGEX)
                if (parts.size >= 10) {
                    val name = parts[2]
                    if (name.startsWith("nvme") && name.contains("p")) return@forEachLine
                    if (name.startsWith("sd") && name.length > 3) return@forEachLine
                    if (name.startsWith("loop") || name.startsWith("ram") || name.startsWith("zram")) return@forEachLine
                    r += parts[5].toLongOrNull() ?: 0L
                    w += parts[9].toLongOrNull() ?: 0L
                }
            }
        } catch (_: Exception) {}
        return r to w
    }

    fun readNetTotals(): Pair<Long, Long> {
        var rx = 0L; var tx = 0L
        try {
            File("/proc/net/dev").forEachLine { line ->
                if (!line.contains(":")) return@forEachLine
                val iface = line.substringBefore(":").trim()
                if (iface == "lo") return@forEachLine
                val nums = line.substringAfter(":").trim().split(WS_REGEX)
                if (nums.size >= 9) {
                    rx += nums[0].toLongOrNull() ?: 0L
                    tx += nums[8].toLongOrNull() ?: 0L
                }
            }
        } catch (_: Exception) {}
        return rx to tx
    }

    private fun readCpuTempC(): Int? {
        return try {
            val base = File("/sys/class/thermal")
            val temps = base.listFiles { f -> f.name.startsWith("thermal_zone") }.orEmpty().mapNotNull { zone ->
                val t = File(zone, "temp").takeIf { it.canRead() }?.readText()?.trim()?.toIntOrNull() ?: return@mapNotNull null
                if (t > 1000) t / 1000 else t
            }.filter { it in 15..120 }
            temps.maxOrNull()
        } catch (_: Exception) { null }
    }

    private fun readDistro(): Pair<String, String> {
        var id = "linux"; var pretty = "Linux"
        try {
            File("/etc/os-release").takeIf { it.exists() }?.forEachLine { line ->
                if (line.startsWith("ID=")) id = line.removePrefix("ID=").trim('"')
                if (line.startsWith("PRETTY_NAME=")) pretty = line.removePrefix("PRETTY_NAME=").trim('"')
            }
        } catch (_: Exception) {}
        return pretty to id
    }

    private fun readCpuModel(): String {
        return try {
            var model = ""
            File("/proc/cpuinfo").forEachLine { line ->
                if (model.isEmpty() && line.startsWith("model name")) {
                    model = line.substringAfter(":").trim()
                }
            }
            model.ifBlank { "Linux CPU" }
        } catch (_: Exception) { "Linux CPU" }
    }

    private fun readGpuModel(): String {
        if (!AndroidRuntimeManager.commandExists("lspci")) return ""
        val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("lspci"), timeoutSeconds = 2) ?: return ""
        val line = res.second.lineSequence().firstOrNull {
            it.contains("VGA compatible", true) || it.contains("3D controller", true)
        } ?: return ""
        return line.substringAfter(":").substringAfter(":").trim().take(48)
    }

    private fun readBattery(): Pair<Int?, Boolean> {
        return try {
            val bat = File("/sys/class/power_supply").listFiles()?.firstOrNull { it.name.startsWith("BAT") } ?: return null to false
            val cap = File(bat, "capacity").takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull()
            val status = File(bat, "status").takeIf { it.exists() }?.readText()?.trim().orEmpty()
            cap to status.equals("Charging", ignoreCase = true)
        } catch (_: Exception) { null to false }
    }

    private fun readLineOrEmpty(path: String): String =
        try { File(path).takeIf { it.canRead() }?.readText()?.trim().orEmpty() } catch (_: Exception) { "" }

    private fun readTokenFile(path: String): List<String> =
        readLineOrEmpty(path).split(WS_REGEX).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun readBracketedModes(path: String): Pair<List<String>, String> {
        val raw = readLineOrEmpty(path)
        if (raw.isEmpty()) return emptyList<String>() to ""
        var active = ""
        val modes = raw.split(WS_REGEX).mapNotNull { tok ->
            val t = tok.trim()
            if (t.isEmpty()) null
            else if (t.startsWith("[") && t.endsWith("]")) {
                active = t.removeSurrounding("[", "]")
                active
            } else t
        }.distinct()
        return modes to active
    }

    private fun readMountedFsTypes(): List<String> {
        val known = setOf("ext4", "btrfs", "xfs", "f2fs", "zfs")
        val found = LinkedHashSet<String>()
        try {
            File("/proc/mounts").forEachLine { line ->
                val parts = line.split(WS_REGEX)
                if (parts.size >= 3 && parts[2] in known) found.add(parts[2])
            }
        } catch (_: Exception) {}
        return found.toList()
    }

    private fun readBlockDevices(): List<BlockDeviceInfo> {
        val list = mutableListOf<BlockDeviceInfo>()
        try {
            File("/sys/block").listFiles().orEmpty().forEach { dev ->
                val name = dev.name
                if (name.startsWith("loop") || name.startsWith("ram") || name.startsWith("zram") || name.startsWith("dm-")) return@forEach
                val sizeSectors = File(dev, "size").takeIf { it.canRead() }?.readText()?.trim()?.toLongOrNull() ?: 0L
                if (sizeSectors <= 0L) return@forEach
                val rot = File(dev, "queue/rotational").takeIf { it.canRead() }?.readText()?.trim() == "1"
                val (scheds, active) = readBracketedModes(File(dev, "queue/scheduler").absolutePath)
                val ra = File(dev, "queue/read_ahead_kb").takeIf { it.canRead() }?.readText()?.trim()?.toIntOrNull() ?: 128
                list.add(
                    BlockDeviceInfo(
                        name = name,
                        isRotational = rot,
                        sizeGb = (sizeSectors * 512.0) / 1_073_741_824.0,
                        currentScheduler = active,
                        availableSchedulers = scheds,
                        readAheadKb = ra,
                    )
                )
            }
        } catch (_: Exception) {}
        return list.sortedBy { it.name }
    }
}

// --- Compose Canvas Charts ---
@Composable
fun SparklineChart(
    values: List<Float>,
    color: Color,
    maxOverride: Float? = null,
    secondaryValues: List<Float>? = null,
    secondaryColor: Color = SysEmerald,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        // Subtle horizontal gridlines
        for (i in 1..3) {
            val y = h * (i / 4f)
            drawLine(
                color = Color.White.copy(alpha = 0.06f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
            )
        }

        val combinedMax = maxOf(
            maxOverride ?: 1f,
            values.maxOrNull() ?: 1f,
            secondaryValues?.maxOrNull() ?: 0f,
        ).coerceAtLeast(1f)

        fun drawSeries(series: List<Float>, c: Color, fill: Boolean) {
            if (series.size < 2) return
            val stepX = w / (series.size - 1).coerceAtLeast(1)
            val linePath = Path()
            val fillPath = Path()
            series.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = h - ((v / combinedMax).coerceIn(0f, 1f) * (h - 6f)) - 3f
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            if (fill) {
                fillPath.lineTo((series.size - 1) * stepX, h)
                fillPath.close()
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(listOf(c.copy(alpha = 0.34f), c.copy(alpha = 0.02f))),
                )
            }
            drawPath(path = linePath, color = c, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
            val lastY = h - ((series.last() / combinedMax).coerceIn(0f, 1f) * (h - 6f)) - 3f
            drawCircle(color = c, radius = 4f, center = Offset((series.size - 1) * stepX, lastY))
            drawCircle(color = Color.White, radius = 1.8f, center = Offset((series.size - 1) * stepX, lastY))
        }

        drawSeries(values, color, fill = true)
        if (secondaryValues != null) drawSeries(secondaryValues, secondaryColor, fill = true)
    }
}

@Composable
private fun RadialGauge(
    percent: Int,
    label: String,
    subtitle: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(86.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 9.dp.toPx()
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(stroke / 2f, stroke / 2f)
                drawArc(
                    color = Color.White.copy(alpha = 0.08f),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    brush = Brush.sweepGradient(listOf(color.copy(alpha = 0.7f), color)),
                    startAngle = 135f,
                    sweepAngle = 270f * (percent.coerceIn(0, 100) / 100f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$percent%", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SysText)
                Text(label, fontSize = 9.5.sp, color = SysMuted)
            }
        }
        Text(subtitle, fontSize = 10.5.sp, color = SysMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// --- Telos System & Adaptive Linux Kernel Tweaks Dialog ---
@Composable
fun TelosSystemDialog(
    accentSoft: Color,
    onStatus: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var sysInfo by remember { mutableStateOf<SysInfoSnapshot?>(null) }
    var telemetry by remember { mutableStateOf(LiveTelemetry()) }
    var cpuHist by remember { mutableStateOf(List(28) { 0f }) }
    var ramHist by remember { mutableStateOf(List(28) { 0f }) }
    var diskReadHist by remember { mutableStateOf(List(28) { 0f }) }
    var diskWriteHist by remember { mutableStateOf(List(28) { 0f }) }
    var netRxHist by remember { mutableStateOf(List(28) { 0f }) }
    var netTxHist by remember { mutableStateOf(List(28) { 0f }) }

    var draftValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selectedGovernor by remember { mutableStateOf<String?>(null) }
    var selectedThp by remember { mutableStateOf<String?>(null) }
    var selectedSchedulers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var activeCategory by remember { mutableStateOf<TweakCategory?>(null) }
    var previewScript by remember { mutableStateOf<String?>(null) }
    var localStatus by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val info = withContext(Dispatchers.IO) { LinuxSystemEngine.probeCapabilities() }
        sysInfo = info
        draftValues = LinuxSystemEngine.buildProfileValues(info, "balanced")
        selectedGovernor = info.activeGovernor.takeIf { it.isNotBlank() }
        selectedThp = info.activeThp.takeIf { it.isNotBlank() }
        selectedSchedulers = info.blockDevices.associate { it.name to it.recommendedScheduler }
        while (true) {
            val s = withContext(Dispatchers.IO) { LinuxSystemEngine.sampleTelemetry() }
            telemetry = s
            cpuHist = (cpuHist.drop(1) + s.cpuPct.toFloat())
            ramHist = (ramHist.drop(1) + s.ramPct.toFloat())
            diskReadHist = (diskReadHist.drop(1) + s.diskReadMbS)
            diskWriteHist = (diskWriteHist.drop(1) + s.diskWriteMbS)
            netRxHist = (netRxHist.drop(1) + s.netRxKbS)
            netTxHist = (netTxHist.drop(1) + s.netTxKbS)
            delay(1500L)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = SysBg,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .fillMaxHeight(0.88f)
                .border(1.dp, SysBorder, RoundedCornerShape(18.dp)),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Header
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(11.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFF4F46E5), SysCyan))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Memory, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                        }
                        Column {
                            Text("Telos System · Linux Kernel Studio", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = SysText)
                            Text(
                                sysInfo?.let { "${it.distro} · Kernel ${it.kernel} · ${it.cpuCores} threads" } ?: "Probing Linux kernel & hardware…",
                                fontSize = 11.5.sp,
                                color = SysMuted,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val tabs = listOf("Live Dashboard", "Kernel Tweaks", "Hardware & Storage")
                        tabs.forEachIndexed { idx, label ->
                            Surface(
                                color = if (tab == idx) accentSoft.copy(alpha = 0.22f) else SysCard,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier
                                    .border(1.dp, if (tab == idx) accentSoft else SysBorder, RoundedCornerShape(9.dp))
                                    .clickable { tab = idx },
                            ) {
                                Text(label, fontSize = 12.sp, fontWeight = if (tab == idx) FontWeight.SemiBold else FontWeight.Normal, color = if (tab == idx) SysText else SysMuted, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = SysMuted) }
                    }
                }

                if (localStatus.isNotBlank()) {
                    Surface(color = accentSoft.copy(alpha = 0.14f), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(localStatus, fontSize = 11.5.sp, color = SysText, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }

                val info = sysInfo
                if (info == null) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentSoft)
                    }
                } else when (tab) {
                    0 -> SystemDashboardTab(info, telemetry, cpuHist, ramHist, diskReadHist, diskWriteHist, netRxHist, netTxHist, modifier = Modifier.weight(1f))
                    1 -> KernelTweaksTab(
                        info = info,
                        draftValues = draftValues,
                        selectedGovernor = selectedGovernor,
                        selectedThp = selectedThp,
                        selectedSchedulers = selectedSchedulers,
                        activeCategory = activeCategory,
                        busy = busy,
                        onSelectCategory = { activeCategory = it },
                        onSetValue = { k, v -> draftValues = draftValues + (k to v) },
                        onSetGovernor = { selectedGovernor = it },
                        onSetThp = { selectedThp = it },
                        onSetScheduler = { d, s -> selectedSchedulers = selectedSchedulers + (d to s) },
                        onApplyProfile = { pid ->
                            draftValues = LinuxSystemEngine.buildProfileValues(info, pid)
                            if (info.cpuGovernors.isNotEmpty()) {
                                selectedGovernor = when (pid) {
                                    "gaming" -> info.cpuGovernors.firstOrNull { it == "performance" } ?: info.activeGovernor
                                    "battery" -> info.cpuGovernors.firstOrNull { it == "powersave" } ?: info.activeGovernor
                                    else -> info.cpuGovernors.firstOrNull { it == "schedutil" || it == "ondemand" } ?: info.activeGovernor
                                }
                            }
                            if (info.thpModes.isNotEmpty()) {
                                selectedThp = when (pid) {
                                    "gaming" -> info.thpModes.firstOrNull { it == "madvise" || it == "always" } ?: info.activeThp
                                    else -> info.thpModes.firstOrNull { it == "madvise" } ?: info.activeThp
                                }
                            }
                            localStatus = "Loaded '$pid' preset tuned for ${info.distro} (${info.cpuCores}c, ${"%.0f".format(info.ramTotalGb)} GB RAM${if (info.hasZram) ", ZRAM" else ""})"
                        },
                        onPreview = {
                            previewScript = LinuxSystemEngine.generateApplyScript(info, draftValues, selectedGovernor, selectedThp, selectedSchedulers)
                        },
                        onApply = {
                            val script = LinuxSystemEngine.generateApplyScript(info, draftValues, selectedGovernor, selectedThp, selectedSchedulers)
                            scope.launch {
                                busy = true
                                val (_, msg) = withContext(Dispatchers.IO) { LinuxSystemEngine.applyScriptPrivileged(script) }
                                busy = false
                                localStatus = msg
                                onStatus(msg)
                                sysInfo = withContext(Dispatchers.IO) { LinuxSystemEngine.probeCapabilities() }
                            }
                        },
                        onRevert = {
                            scope.launch {
                                busy = true
                                val (_, msg) = withContext(Dispatchers.IO) { LinuxSystemEngine.revertAllTweaks() }
                                busy = false
                                localStatus = msg
                                onStatus(msg)
                                sysInfo = withContext(Dispatchers.IO) { LinuxSystemEngine.probeCapabilities() }
                            }
                        },
                        onDropCaches = {
                            scope.launch {
                                busy = true
                                val (_, msg) = withContext(Dispatchers.IO) { LinuxSystemEngine.dropCachesPrivileged() }
                                busy = false
                                localStatus = msg
                            }
                        },
                        onFsTrim = {
                            scope.launch {
                                busy = true
                                val (_, msg) = withContext(Dispatchers.IO) { LinuxSystemEngine.runFsTrimPrivileged() }
                                busy = false
                                localStatus = msg
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    2 -> HardwareTab(info, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    if (previewScript != null) {
        Dialog(onDismissRequest = { previewScript = null }) {
            Surface(color = SysPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.width(680.dp).heightIn(max = 520.dp).border(1.dp, SysBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Generated Kernel Script (Preview)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = SysText)
                    Surface(color = Color(0xFF0C0E14), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                        LazyColumn(modifier = Modifier.padding(12.dp)) {
                            item {
                                Text(previewScript!!, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFFCBD5E1))
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            ClipboardHistory.copyToClipboard(previewScript!!)
                            localStatus = "Script copied to clipboard"
                            previewScript = null
                        }) { Text("Copy Script") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { previewScript = null }) { Text("Close") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemDashboardTab(
    info: SysInfoSnapshot,
    t: LiveTelemetry,
    cpuHist: List<Float>,
    ramHist: List<Float>,
    diskReadHist: List<Float>,
    diskWriteHist: List<Float>,
    netRxHist: List<Float>,
    netTxHist: List<Float>,
    modifier: Modifier,
) {
    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Radial Gauges Row
        item {
            Surface(color = SysPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().border(1.dp, SysBorder, RoundedCornerShape(14.dp))) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    RadialGauge(t.cpuPct, "CPU", t.cpuTempC?.let { "${it}°C · Load ${t.loadAvg1m}" } ?: "Load ${t.loadAvg1m}", SysCyan)
                    RadialGauge(t.ramPct, "RAM", "${"%.1f".format(t.ramUsedGb)}/${"%.1f".format(t.ramTotalGb)} GB", SysEmerald)
                    if (t.swapTotalGb > 0.05) {
                        val sp = ((t.swapUsedGb / t.swapTotalGb) * 100).toInt().coerceIn(0, 100)
                        RadialGauge(sp, if (info.hasZram) "ZRAM" else "SWAP", "${"%.1f".format(t.swapUsedGb)}/${"%.1f".format(t.swapTotalGb)} GB", SysViolet)
                    }
                    if (info.hasBattery && info.batteryPercent != null) {
                        RadialGauge(info.batteryPercent, "BAT", if (info.batteryCharging) "Charging" else "Discharging", SysAmber)
                    }
                }
            }
        }

        // CPU + RAM live sparklines
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartCard("CPU Utilization", "${t.cpuPct}%", info.activeGovernor.ifBlank { "${info.cpuCores} cores" }, SysCyan, Modifier.weight(1f)) {
                    SparklineChart(cpuHist, SysCyan, maxOverride = 100f, modifier = Modifier.fillMaxWidth().height(98.dp))
                }
                ChartCard("Memory Usage", "${t.ramPct}%", "Cache ${"%.1f".format(t.ramCacheGb)} GB", SysEmerald, Modifier.weight(1f)) {
                    SparklineChart(ramHist, SysEmerald, maxOverride = 100f, modifier = Modifier.fillMaxWidth().height(98.dp))
                    Spacer(Modifier.height(6.dp))
                    // Segmented RAM bar
                    val total = t.ramTotalGb.coerceAtLeast(0.1)
                    val usedFrac = (t.ramUsedGb / total).toFloat().coerceIn(0f, 1f)
                    val cacheFrac = (t.ramCacheGb / total).toFloat().coerceIn(0f, 1f - usedFrac)
                    val freeFrac = (1f - usedFrac - cacheFrac).coerceAtLeast(0f)
                    Row(modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF10131A))) {
                        if (usedFrac > 0.01f) Box(Modifier.weight(usedFrac).fillMaxHeight().background(SysEmerald))
                        if (cacheFrac > 0.01f) Box(Modifier.weight(cacheFrac).fillMaxHeight().background(SysCyan.copy(alpha = 0.7f)))
                        if (freeFrac > 0.01f) Box(Modifier.weight(freeFrac).fillMaxHeight().background(Color.Transparent))
                    }
                }
            }
        }

        // Disk I/O + Network throughput sparklines
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartCard("Disk I/O Throughput", "R ${"%.1f".format(t.diskReadMbS)} MB/s", "W ${"%.1f".format(t.diskWriteMbS)} MB/s", Color(0xFF38BDF8), Modifier.weight(1f)) {
                    SparklineChart(diskReadHist, Color(0xFF38BDF8), secondaryValues = diskWriteHist, secondaryColor = SysAmber, maxOverride = 10f, modifier = Modifier.fillMaxWidth().height(92.dp))
                }
                ChartCard("Network Bandwidth", "↓ ${"%.0f".format(t.netRxKbS)} KB/s", "↑ ${"%.0f".format(t.netTxKbS)} KB/s", SysViolet, Modifier.weight(1f)) {
                    SparklineChart(netRxHist, SysCyan, secondaryValues = netTxHist, secondaryColor = SysEmerald, maxOverride = 128f, modifier = Modifier.fillMaxWidth().height(92.dp))
                }
            }
        }

        // Active Kernel Ribbon
        item {
            Surface(color = SysCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, SysBorder, RoundedCornerShape(12.dp))) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricChip("TCP CC", info.activeTcp.ifBlank { "default" }, SysCyan)
                    MetricChip("Governor", info.activeGovernor.ifBlank { "kernel" }, SysAmber)
                    MetricChip("Uptime", t.uptime.ifBlank { "—" }, SysEmerald)
                    MetricChip("Filesystems", info.mountedFsTypes.joinToString(", ").ifBlank { "linux" }, SysRose)
                    MetricChip("Drives", info.blockDevices.joinToString(" · ") { "${it.name} (${it.mediaType})" }.ifBlank { "—" }, SysViolet)
                }
            }
        }
    }
}

@Composable
private fun KernelTweaksTab(
    info: SysInfoSnapshot,
    draftValues: Map<String, String>,
    selectedGovernor: String?,
    selectedThp: String?,
    selectedSchedulers: Map<String, String>,
    activeCategory: TweakCategory?,
    busy: Boolean,
    onSelectCategory: (TweakCategory?) -> Unit,
    onSetValue: (String, String) -> Unit,
    onSetGovernor: (String) -> Unit,
    onSetThp: (String) -> Unit,
    onSetScheduler: (String, String) -> Unit,
    onApplyProfile: (String) -> Unit,
    onPreview: () -> Unit,
    onApply: () -> Unit,
    onRevert: () -> Unit,
    onDropCaches: () -> Unit,
    onFsTrim: () -> Unit,
    modifier: Modifier,
) {
    val tweaks = remember(info, activeCategory) {
        LinuxSystemEngine.availableTweaksFor(info).filter { activeCategory == null || it.category == activeCategory }
    }
    val presentCategories = remember(info) {
        val set = LinuxSystemEngine.availableTweaksFor(info).map { it.category }.toMutableSet()
        if (info.cpuGovernors.isNotEmpty() || info.thpModes.isNotEmpty()) set.add(TweakCategory.SPEED)
        if (info.blockDevices.any { it.availableSchedulers.size > 1 }) set.add(TweakCategory.IO)
        set
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Adaptive Hardware Profiles Strip
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Presets:", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = SysMuted)
            ProfileButton("Balanced", Icons.Rounded.Tune, SysCyan) { onApplyProfile("balanced") }
            ProfileButton("Gaming / Latency", Icons.Rounded.Speed, SysRose) { onApplyProfile("gaming") }
            if (info.hasBattery) {
                ProfileButton("Battery / Quiet", Icons.Rounded.BatteryChargingFull, SysAmber) { onApplyProfile("battery") }
            }
            ProfileButton("Developer / IO", Icons.Rounded.Code, SysEmerald) { onApplyProfile("dev") }
            Spacer(Modifier.weight(1f))
            if (info.hasFstrim) {
                OutlinedButton(onClick = onFsTrim, enabled = !busy, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("SSD TRIM", fontSize = 11.sp)
                }
            }
            OutlinedButton(onClick = onDropCaches, enabled = !busy, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Text("Drop Caches", fontSize = 11.sp)
            }
        }

        // Category Filter Row (strictly hiding unsupported categories!)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CatChip("All", activeCategory == null, SysCyan) { onSelectCategory(null) }
            TweakCategory.entries.filter { it in presentCategories }.forEach { cat ->
                CatChip(cat.label, activeCategory == cat, cat.color) { onSelectCategory(cat) }
            }
        }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Dynamic CPU Governor selector (hidden when kernel exposes no cpufreq!)
            if ((activeCategory == null || activeCategory == TweakCategory.SPEED || activeCategory == TweakCategory.POWER) && info.cpuGovernors.isNotEmpty()) {
                item {
                    TweakCard("CPU Scaling Governor", "Detected from scaling_available_governors (active: ${info.activeGovernor})", SysCyan) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            info.cpuGovernors.forEach { gov ->
                                OptChip(gov, selectedGovernor == gov, SysCyan) { onSetGovernor(gov) }
                            }
                        }
                    }
                }
            }
            // Transparent HugePages (hidden when unsupported)
            if ((activeCategory == null || activeCategory == TweakCategory.SPEED || activeCategory == TweakCategory.RAM) && info.thpModes.isNotEmpty()) {
                item {
                    TweakCard("Transparent HugePages (THP)", "Kernel setting (active: ${info.activeThp}). 'madvise' balances gaming & RAM.", SysViolet) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            info.thpModes.forEach { m ->
                                OptChip(m, selectedThp == m, SysViolet) { onSetThp(m) }
                            }
                        }
                    }
                }
            }
            // Per-drive I/O Scheduler (hidden if drives expose only 1 scheduler)
            if (activeCategory == null || activeCategory == TweakCategory.IO) {
                items(info.blockDevices.filter { it.availableSchedulers.size > 1 }) { drv ->
                    TweakCard(
                        "I/O Scheduler · /dev/${drv.name} (${drv.mediaType}, ${"%.0f".format(drv.sizeGb)} GB)",
                        "Current: ${drv.currentScheduler} · Recommended: ${drv.recommendedScheduler} · read_ahead=${drv.readAheadKb}KB",
                        Color(0xFF38BDF8),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            drv.availableSchedulers.forEach { sched ->
                                OptChip(sched, selectedSchedulers[drv.name] == sched, Color(0xFF38BDF8)) { onSetScheduler(drv.name, sched) }
                            }
                        }
                    }
                }
            }
            // Supported sysctl tweaks ONLY
            items(tweaks, key = { it.key }) { spec ->
                val options = if (spec.key == "net.ipv4.tcp_congestion_control") info.tcpAlgorithms else spec.options
                val cur = info.currentSysctl[spec.key].orEmpty()
                val rec = spec.recommended(info)
                val chosen = draftValues[spec.key] ?: cur
                TweakCard("${spec.label} (${spec.key})", "${spec.description}  [Live: $cur · Rec: $rec]", spec.category.color) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEach { opt ->
                            OptChip(opt, chosen == opt, spec.category.color) { onSetValue(spec.key, opt) }
                        }
                    }
                }
            }
            // Filesystem Advice for ACTUALLY mounted filesystems only
            if ((activeCategory == null || activeCategory == TweakCategory.FS) && info.mountedFsTypes.isNotEmpty()) {
                item {
                    val tips = info.mountedFsTypes.mapNotNull { fs ->
                        when (fs) {
                            "ext4" -> "ext4: add 'noatime,commit=60' in /etc/fstab and enable fstrim.timer for SSDs."
                            "btrfs" -> "btrfs: mount with 'noatime,compress=zstd:1,ssd,discard=async' for speed + smaller disk usage."
                            "xfs" -> "xfs: use 'noatime,logbufs=8' for high-throughput parallel I/O."
                            "f2fs" -> "f2fs: great for NVMe/flash; keep 'noatime,lazytime'."
                            else -> null
                        }
                    }
                    TweakCard("Detected Filesystem Tuning Advice", tips.joinToString("\n"), SysRose) {}
                }
            }
        }

        // Bottom Action Bar
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (info.hasPkexec) "Safe whitelist · persists to /etc/sysctl.d/99-telos-tweaks.conf" else "pkexec not found — use Preview Script to apply manually",
                fontSize = 11.sp,
                color = SysMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRevert, enabled = !busy) { Text("Revert Defaults", fontSize = 12.sp) }
                OutlinedButton(onClick = onPreview) { Text("Preview Script", fontSize = 12.sp) }
                Button(onClick = onApply, enabled = !busy) { Text(if (busy) "Applying…" else "Apply Kernel Tweaks", fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun HardwareTab(info: SysInfoSnapshot, modifier: Modifier) {
    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TweakCard("System & Kernel Identity", "${info.distro}\nKernel: ${info.kernel} (${info.arch})\nHost: ${info.hostname.ifBlank { "localhost" }}", SysCyan) {}
        }
        item {
            TweakCard("Processor & Graphics", "CPU: ${info.cpuModel} (${info.cpuCores} threads)\nGPU: ${info.gpuModel.ifBlank { "Detected via DRM/Wayland" }}\nGovernors: ${info.cpuGovernors.joinToString(", ").ifBlank { "Kernel managed" }}", SysAmber) {}
        }
        item {
            TweakCard("Memory & Swap", "Total RAM: ${"%.1f".format(info.ramTotalGb)} GB\nSwap: ${"%.1f".format(info.swapTotalGb)} GB${if (info.hasZram) " (ZRAM active)" else ""}\nTHP: ${info.activeThp.ifBlank { "n/a" }}", SysEmerald) {}
        }
        if (info.aspmModes.isNotEmpty()) {
            item {
                TweakCard("PCIe ASPM Power Policy", "Active: ${info.activeAspm}  (available: ${info.aspmModes.joinToString(", ")})", SysViolet) {}
            }
        }
        items(info.blockDevices) { d ->
            TweakCard("Storage · /dev/${d.name}", "Type: ${d.mediaType} · Size: ${"%.1f".format(d.sizeGb)} GB · Scheduler: ${d.currentScheduler} · Read-Ahead: ${d.readAheadKb} KB", Color(0xFF38BDF8)) {}
        }
    }
}

@Composable
private fun ChartCard(title: String, primary: String, secondary: String, accent: Color, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = SysPanel, shape = RoundedCornerShape(14.dp), modifier = modifier.border(1.dp, SysBorder, RoundedCornerShape(14.dp))) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                    Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SysText)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(primary, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = accent)
                    Text(secondary, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = SysMuted)
                }
            }
            content()
        }
    }
}

@Composable
private fun TweakCard(title: String, desc: String, accent: Color, content: @Composable () -> Unit) {
    Surface(color = SysCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, SysBorder, RoundedCornerShape(12.dp))) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = SysText)
            }
            Text(desc, fontSize = 11.sp, color = SysMuted)
            content()
        }
    }
}

@Composable
private fun ProfileButton(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(9.dp),
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(9.dp)).clickable(onClick = onClick),
    ) {
        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SysText)
        }
    }
}

@Composable
private fun CatChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Surface(
        color = if (selected) color.copy(alpha = 0.22f) else SysPanel,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.border(1.dp, if (selected) color else SysBorder, RoundedCornerShape(8.dp)).clickable(onClick = onClick),
    ) {
        Text(label, fontSize = 11.sp, color = if (selected) SysText else SysMuted, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
    }
}

@Composable
private fun OptChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Surface(
        color = if (selected) color.copy(alpha = 0.26f) else SysPanel,
        shape = RoundedCornerShape(7.dp),
        modifier = Modifier.border(1.dp, if (selected) color else SysBorder, RoundedCornerShape(7.dp)).clickable(onClick = onClick),
    ) {
        Text(label, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = if (selected) Color.White else SysMuted, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
    }
}

@Composable
private fun MetricChip(label: String, value: String, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 10.sp, color = SysMuted)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
