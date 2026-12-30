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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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

private val NetBg = Color(0xFF141822)
private val NetPanel = Color(0xFF1B202D)
private val NetCard = Color(0xFF232938)
private val NetBorder = Color(0xFF343B4E)
private val NetText = Color(0xFFF3F4F6)
private val NetMuted = Color(0xFFA6B0C3)
private val NetCyan = Color(0xFF60CDFF)
private val NetEmerald = Color(0xFF6CCB5F)
private val NetAmber = Color(0xFFFBBF24)
private val NetViolet = Color(0xFFA78BFA)
private val NetRose = Color(0xFFFB7185)

data class NetInterfaceInfo(
    val name: String,
    val state: String,
    val ipv4: String,
    val mac: String,
    val mtu: String,
    val speedMbps: Int?,
    val rxBytes: Long,
    val txBytes: Long,
    val rxDrops: Long,
    val txDrops: Long,
)

data class WifiNetworkEntry(
    val inUse: Boolean,
    val ssid: String,
    val signal: Int,
    val security: String,
)

data class NetworkCapabilities(
    val hasNmcli: Boolean = false,
    val hasWifi: Boolean = false,
    val wifiEnabled: Boolean = false,
    val hasBluetooth: Boolean = false,
    val hasFirewall: Boolean = false,
    val firewallType: String = "",
    val firewallStatus: String = "",
    val hasSs: Boolean = false,
    val activeConnection: String = "",
    val dnsServers: List<String> = emptyList(),
    val interfaces: List<NetInterfaceInfo> = emptyList(),
)

object LinuxNetworkEngine {
    private val WS_REGEX = Regex("\\s+")
    private val SAFE_HOST_REGEX = Regex("^[a-zA-Z0-9.:-]{1,128}$")
    private val PING_TIME_REGEX = Regex("time=([0-9.]+)\\s*ms")
    private var prevRx = 0L
    private var prevTx = 0L
    private var prevNs = 0L

    fun probe(): NetworkCapabilities {
        val hasNmcli = AndroidRuntimeManager.commandExists("nmcli")
        val hasWifi = hasNmcli && detectHasWifi()
        val wifiOn = if (hasWifi) {
            AndroidRuntimeManager.runCaptureWithTimeout(listOf("nmcli", "radio", "wifi"), 2)?.second?.trim().equals("enabled", true)
        } else false
        val hasBt = File("/sys/class/bluetooth").listFiles()?.isNotEmpty() == true && AndroidRuntimeManager.commandExists("bluetoothctl")
        val (fwType, fwStatus) = detectFirewall()
        val activeConn = if (hasNmcli) readActiveConnection() else ""
        val dns = readDnsServers()
        return NetworkCapabilities(
            hasNmcli = hasNmcli,
            hasWifi = hasWifi,
            wifiEnabled = wifiOn,
            hasBluetooth = hasBt,
            hasFirewall = fwType.isNotEmpty(),
            firewallType = fwType,
            firewallStatus = fwStatus,
            hasSs = AndroidRuntimeManager.commandExists("ss"),
            activeConnection = activeConn,
            dnsServers = dns,
            interfaces = readInterfaces(),
        )
    }

    fun sampleThroughput(): Pair<Float, Float> {
        val now = System.nanoTime()
        val dt = if (prevNs > 0L) ((now - prevNs) / 1_000_000_000.0).coerceAtLeast(0.25) else 1.0
        prevNs = now
        val (rx, tx) = LinuxSystemEngine.readNetTotals()
        val rxKb = if (prevRx > 0L) ((rx - prevRx).coerceAtLeast(0L) / 1024.0 / dt).toFloat() else 0f
        val txKb = if (prevTx > 0L) ((tx - prevTx).coerceAtLeast(0L) / 1024.0 / dt).toFloat() else 0f
        prevRx = rx
        prevTx = tx
        return rxKb to txKb
    }

    fun scanWifi(): List<WifiNetworkEntry> {
        if (!AndroidRuntimeManager.commandExists("nmcli")) return emptyList()
        val res = AndroidRuntimeManager.runCaptureWithTimeout(
            listOf("nmcli", "-t", "-f", "IN-USE,SSID,SIGNAL,SECURITY", "device", "wifi", "list", "--rescan", "auto"),
            timeoutSeconds = 6,
        ) ?: return emptyList()
        val map = LinkedHashMap<String, WifiNetworkEntry>()
        res.second.lineSequence().forEach { line ->
            val parts = line.split(":")
            if (parts.size >= 4) {
                val ssid = parts[1].trim()
                if (ssid.isEmpty()) return@forEach
                val inUse = parts[0].trim() == "*"
                val sig = parts[2].trim().toIntOrNull() ?: 0
                val sec = parts.drop(3).joinToString(":").trim().ifBlank { "Open" }
                val existing = map[ssid]
                if (existing == null || inUse || sig > existing.signal) {
                    map[ssid] = WifiNetworkEntry(inUse, ssid, sig, sec)
                }
            }
        }
        return map.values.sortedWith(compareByDescending<WifiNetworkEntry> { it.inUse }.thenByDescending { it.signal })
    }

    fun toggleWifi(enable: Boolean): Boolean {
        if (!AndroidRuntimeManager.commandExists("nmcli")) return false
        val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("nmcli", "radio", "wifi", if (enable) "on" else "off"), 4)
        return res != null && res.first == 0
    }

    fun connectWifi(ssid: String, password: String?): Pair<Boolean, String> {
        if (!AndroidRuntimeManager.commandExists("nmcli")) return false to "nmcli not available"
        val args = mutableListOf("nmcli", "device", "wifi", "connect", ssid)
        if (!password.isNullOrBlank()) args.addAll(listOf("password", password))
        val res = AndroidRuntimeManager.runCaptureWithTimeout(args, timeoutSeconds = 18) ?: return false to "Connection timed out"
        return if (res.first == 0) true to "Connected to $ssid" else false to (res.second.trim().ifBlank { "Connection failed" })
    }

    fun toggleBluetooth(on: Boolean): Boolean {
        if (!AndroidRuntimeManager.commandExists("bluetoothctl")) return false
        val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("bluetoothctl", "power", if (on) "on" else "off"), 4)
        return res != null && res.first == 0
    }

    fun applyDnsPreset(connectionName: String, dnsServers: List<String>): Pair<Boolean, String> {
        if (!AndroidRuntimeManager.commandExists("nmcli")) return false to "Install NetworkManager (nmcli) to change DNS"
        if (connectionName.isBlank()) return false to "No active NetworkManager connection found"
        val args = if (dnsServers.isEmpty()) {
            listOf("nmcli", "con", "mod", connectionName, "ipv4.dns", "", "ipv4.ignore-auto-dns", "no")
        } else {
            listOf("nmcli", "con", "mod", connectionName, "ipv4.dns", dnsServers.joinToString(" "), "ipv4.ignore-auto-dns", "yes")
        }
        val mod = AndroidRuntimeManager.runCaptureWithTimeout(args, 5) ?: return false to "DNS update timed out"
        if (mod.first != 0) return false to (mod.second.trim().ifBlank { "Failed to update DNS" })
        AndroidRuntimeManager.runCaptureWithTimeout(listOf("nmcli", "con", "up", connectionName), 8)
        return true to (if (dnsServers.isEmpty()) "Reset DNS to Automatic (DHCP)" else "DNS set to ${dnsServers.joinToString(", ")}")
    }

    fun runPingTest(host: String): List<Float> {
        val clean = host.trim()
        if (!SAFE_HOST_REGEX.matches(clean)) return emptyList()
        val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("ping", "-c", "4", "-W", "2", clean), timeoutSeconds = 10)
            ?: return emptyList()
        return res.second.lineSequence().mapNotNull { line ->
            PING_TIME_REGEX.find(line)?.groupValues?.get(1)?.toFloatOrNull()
        }.toList()
    }

    fun readListeningPorts(): List<String> {
        if (!AndroidRuntimeManager.commandExists("ss")) return emptyList()
        val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("ss", "-tulpn"), 3) ?: return emptyList()
        return res.second.lineSequence().drop(1).map { it.trim() }.filter { it.isNotEmpty() }.take(25).toList()
    }

    private fun detectHasWifi(): Boolean {
        val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("nmcli", "-t", "-f", "TYPE", "device"), 2) ?: return false
        return res.second.lineSequence().any { it.trim().equals("wifi", true) }
    }

    private fun readActiveConnection(): String {
        val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("nmcli", "-t", "-f", "NAME,TYPE", "connection", "show", "--active"), 2) ?: return ""
        return res.second.lineSequence()
            .map { it.split(":") }
            .firstOrNull { it.size >= 2 && it[1] != "loopback" }
            ?.get(0)?.trim().orEmpty()
    }

    private fun detectFirewall(): Pair<String, String> {
        if (AndroidRuntimeManager.commandExists("firewall-cmd")) {
            val st = AndroidRuntimeManager.runCaptureWithTimeout(listOf("firewall-cmd", "--state"), 2)?.second?.trim().orEmpty()
            return "firewalld" to st.ifBlank { "installed" }
        }
        if (AndroidRuntimeManager.commandExists("ufw")) {
            return "ufw" to "installed"
        }
        return "" to ""
    }

    private fun readDnsServers(): List<String> {
        val out = mutableListOf<String>()
        try {
            File("/etc/resolv.conf").takeIf { it.exists() }?.forEachLine { line ->
                if (line.trim().startsWith("nameserver ")) {
                    out.add(line.trim().removePrefix("nameserver").trim())
                }
            }
        } catch (_: Exception) {}
        return out.distinct()
    }

    private fun readInterfaces(): List<NetInterfaceInfo> {
        val ips = readIpv4Map()
        val list = mutableListOf<NetInterfaceInfo>()
        try {
            File("/sys/class/net").listFiles().orEmpty().sortedBy { it.name }.forEach { dir ->
                val name = dir.name
                if (name == "lo") return@forEach
                val state = readFile(File(dir, "operstate")).ifBlank { "unknown" }
                val mac = readFile(File(dir, "address"))
                val mtu = readFile(File(dir, "mtu"))
                val speed = readFile(File(dir, "speed")).toIntOrNull()?.takeIf { it > 0 }
                val rx = readFile(File(dir, "statistics/rx_bytes")).toLongOrNull() ?: 0L
                val tx = readFile(File(dir, "statistics/tx_bytes")).toLongOrNull() ?: 0L
                val rxDrop = readFile(File(dir, "statistics/rx_dropped")).toLongOrNull() ?: 0L
                val txDrop = readFile(File(dir, "statistics/tx_dropped")).toLongOrNull() ?: 0L
                list.add(NetInterfaceInfo(name, state, ips[name].orEmpty(), mac, mtu, speed, rx, tx, rxDrop, txDrop))
            }
        } catch (_: Exception) {}
        return list
    }

    private fun readIpv4Map(): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        if (!AndroidRuntimeManager.commandExists("ip")) return map
        val res = AndroidRuntimeManager.runCaptureWithTimeout(listOf("ip", "-4", "-o", "addr", "show"), 2) ?: return map
        res.second.lineSequence().forEach { line ->
            val p = line.trim().split(WS_REGEX)
            if (p.size >= 4) map[p[1]] = p[3]
        }
        return map
    }

    private fun readFile(f: File): String = try { if (f.canRead()) f.readText().trim() else "" } catch (_: Exception) { "" }
}

private fun fmtBytesShort(b: Long): String {
    if (b < 1024) return "$b B"
    val kb = b / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}

@Composable
fun TelosNetworkDialog(
    accentSoft: Color,
    onStatus: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var caps by remember { mutableStateOf<NetworkCapabilities?>(null) }
    var rxHist by remember { mutableStateOf(List(30) { 0f }) }
    var txHist by remember { mutableStateOf(List(30) { 0f }) }
    var curRx by remember { mutableStateOf(0f) }
    var curTx by remember { mutableStateOf(0f) }
    var wifiList by remember { mutableStateOf<List<WifiNetworkEntry>>(emptyList()) }
    var connectTarget by remember { mutableStateOf<WifiNetworkEntry?>(null) }
    var wifiPassword by remember { mutableStateOf("") }
    var pingHost by remember { mutableStateOf("1.1.1.1") }
    var pingSamples by remember { mutableStateOf<List<Float>>(emptyList()) }
    var pinging by remember { mutableStateOf(false) }
    var ports by remember { mutableStateOf<List<String>>(emptyList()) }
    var localMsg by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val c = withContext(Dispatchers.IO) { LinuxNetworkEngine.probe() }
        caps = c
        if (c.hasWifi && c.wifiEnabled) {
            wifiList = withContext(Dispatchers.IO) { LinuxNetworkEngine.scanWifi() }
        }
        if (c.hasSs) {
            ports = withContext(Dispatchers.IO) { LinuxNetworkEngine.readListeningPorts() }
        }
        while (true) {
            val (rx, tx) = withContext(Dispatchers.IO) { LinuxNetworkEngine.sampleThroughput() }
            curRx = rx
            curTx = tx
            rxHist = rxHist.drop(1) + rx
            txHist = txHist.drop(1) + tx
            delay(1200L)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = NetBg,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.86f)
                .border(1.dp, NetBorder, RoundedCornerShape(18.dp)),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Header
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(11.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFF0284C7), NetCyan))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Wifi, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                        }
                        Column {
                            Text("Telos Network · Linux Edition", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NetText)
                            Text(
                                caps?.let {
                                    "Active: ${it.activeConnection.ifBlank { "Offline" }} · DNS: ${it.dnsServers.take(2).joinToString(", ").ifBlank { "auto" }}"
                                } ?: "Detecting Linux network interfaces…",
                                fontSize = 11.5.sp,
                                color = NetMuted,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val c = caps
                        val tabs = buildList {
                            add(0 to "Overview & Live Graph")
                            if (c?.hasWifi == true) add(1 to "Wi-Fi")
                            add(2 to "DNS & Ping Lab")
                            if (c?.hasSs == true) add(3 to "Open Ports")
                        }
                        tabs.forEach { (id, label) ->
                            Surface(
                                color = if (tab == id) accentSoft.copy(alpha = 0.22f) else NetCard,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.border(1.dp, if (tab == id) accentSoft else NetBorder, RoundedCornerShape(9.dp)).clickable { tab = id },
                            ) {
                                Text(label, fontSize = 12.sp, color = if (tab == id) NetText else NetMuted, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = NetMuted) }
                    }
                }

                if (localMsg.isNotBlank()) {
                    Surface(color = accentSoft.copy(alpha = 0.14f), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(localMsg, fontSize = 11.5.sp, color = NetText, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }

                val c = caps
                if (c == null) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentSoft)
                    }
                } else when (tab) {
                    0 -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Surface(color = NetPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().border(1.dp, NetBorder, RoundedCornerShape(14.dp))) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Live Download / Upload Throughput", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NetText)
                                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            Text("↓ ${"%.1f".format(curRx)} KB/s", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NetCyan)
                                            Text("↑ ${"%.1f".format(curTx)} KB/s", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NetEmerald)
                                        }
                                    }
                                    SparklineChart(rxHist, NetCyan, secondaryValues = txHist, secondaryColor = NetEmerald, maxOverride = 128f, modifier = Modifier.fillMaxWidth().height(130.dp))
                                }
                            }
                        }

                        // Quick capability-gated toggles (hides BT/Wi-Fi/Firewall if not present!)
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (c.hasWifi) {
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            val next = !c.wifiEnabled
                                            withContext(Dispatchers.IO) { LinuxNetworkEngine.toggleWifi(next) }
                                            caps = withContext(Dispatchers.IO) { LinuxNetworkEngine.probe() }
                                            localMsg = if (next) "Wi-Fi enabled" else "Wi-Fi disabled"
                                        }
                                    }) { Text(if (c.wifiEnabled) "Wi-Fi: ON" else "Wi-Fi: OFF", fontSize = 12.sp, color = if (c.wifiEnabled) NetEmerald else NetMuted) }
                                }
                                if (c.hasBluetooth) {
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { LinuxNetworkEngine.toggleBluetooth(true) }
                                            localMsg = "Bluetooth powered on"
                                        }
                                    }) { Text("Bluetooth", fontSize = 12.sp) }
                                    OutlinedButton(onClick = { SystemControls.openBluetoothSettings() }) { Text("BT Devices", fontSize = 12.sp) }
                                }
                                if (c.hasFirewall) {
                                    Surface(color = NetCard, shape = RoundedCornerShape(9.dp), modifier = Modifier.border(1.dp, NetBorder, RoundedCornerShape(9.dp))) {
                                        Text("Firewall: ${c.firewallType} (${c.firewallStatus})", fontSize = 11.5.sp, color = NetAmber, modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp))
                                    }
                                }
                                if (c.hasNmcli) {
                                    OutlinedButton(onClick = { SystemControls.openNetworkSettings() }) { Text("Advanced NM", fontSize = 12.sp) }
                                }
                            }
                        }

                        // Interfaces
                        items(c.interfaces, key = { it.name }) { iface ->
                            val isUp = iface.state.equals("up", true)
                            Surface(color = NetCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, if (isUp) NetEmerald.copy(alpha = 0.4f) else NetBorder, RoundedCornerShape(12.dp))) {
                                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (isUp) NetEmerald else NetMuted))
                                            Text(iface.name, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = NetText)
                                            Text(iface.state.uppercase(), fontSize = 10.sp, color = if (isUp) NetEmerald else NetMuted)
                                            if (iface.speedMbps != null) Text("${iface.speedMbps} Mbps", fontSize = 10.5.sp, color = NetCyan)
                                        }
                                        Text("IPv4: ${iface.ipv4.ifBlank { "—" }}  ·  MAC: ${iface.mac.ifBlank { "—" }}  ·  MTU: ${iface.mtu}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = NetMuted)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("↓ ${fmtBytesShort(iface.rxBytes)}  ↑ ${fmtBytesShort(iface.txBytes)}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = NetCyan)
                                        Text("Drops: ${iface.rxDrops}/${iface.txDrops}", fontSize = 10.sp, color = if (iface.rxDrops + iface.txDrops > 0) NetRose else NetMuted)
                                    }
                                }
                            }
                        }
                    }

                    1 -> Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Available Wi-Fi Networks (${wifiList.size})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = NetText)
                            OutlinedButton(onClick = {
                                scope.launch {
                                    localMsg = "Scanning Wi-Fi…"
                                    wifiList = withContext(Dispatchers.IO) { LinuxNetworkEngine.scanWifi() }
                                    localMsg = "Found ${wifiList.size} network(s)"
                                }
                            }) { Text("Rescan", fontSize = 11.5.sp) }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(wifiList, key = { it.ssid }) { net ->
                                Surface(
                                    color = NetCard,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                        .border(1.dp, if (net.inUse) NetEmerald.copy(alpha = 0.6f) else NetBorder, RoundedCornerShape(10.dp))
                                        .clickable {
                                            if (!net.inUse) {
                                                wifiPassword = ""
                                                connectTarget = net
                                            }
                                        },
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column {
                                            Text(net.ssid, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NetText)
                                            Text("${net.security}${if (net.inUse) " · Connected" else ""}", fontSize = 11.sp, color = if (net.inUse) NetEmerald else NetMuted)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SignalBars(net.signal)
                                            Text("${net.signal}%", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = NetCyan)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (c.hasNmcli) {
                            item {
                                Surface(color = NetCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, NetBorder, RoundedCornerShape(12.dp))) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("DNS Resolver Presets (NetworkManager)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NetText)
                                        Text("Active: ${c.dnsServers.joinToString(", ").ifBlank { "Auto" }} on '${c.activeConnection.ifBlank { "none" }}'", fontSize = 11.sp, color = NetMuted)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(
                                                "Cloudflare (1.1.1.1)" to listOf("1.1.1.1", "1.0.0.1"),
                                                "Quad9 (9.9.9.9)" to listOf("9.9.9.9", "149.112.112.112"),
                                                "Google (8.8.8.8)" to listOf("8.8.8.8", "8.8.4.4"),
                                                "Auto (DHCP)" to emptyList(),
                                            ).forEach { (label, servers) ->
                                                OutlinedButton(onClick = {
                                                    scope.launch {
                                                        val (_, msg) = withContext(Dispatchers.IO) { LinuxNetworkEngine.applyDnsPreset(c.activeConnection, servers) }
                                                        localMsg = msg
                                                        onStatus(msg)
                                                        caps = withContext(Dispatchers.IO) { LinuxNetworkEngine.probe() }
                                                    }
                                                }) { Text(label, fontSize = 11.sp) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Surface(color = NetPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().border(1.dp, NetBorder, RoundedCornerShape(14.dp))) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Ping Latency Lab", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NetText)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(value = pingHost, onValueChange = { pingHost = it }, singleLine = true, modifier = Modifier.weight(1f))
                                        Button(enabled = !pinging, onClick = {
                                            scope.launch {
                                                pinging = true
                                                val s = withContext(Dispatchers.IO) { LinuxNetworkEngine.runPingTest(pingHost) }
                                                pingSamples = s
                                                pinging = false
                                                localMsg = if (s.isNotEmpty()) "Ping avg: ${"%.1f".format(s.average())} ms (${s.size}/4 replies)" else "No ping response or invalid host"
                                            }
                                        }) { Text(if (pinging) "Testing…" else "Run Ping", fontSize = 12.sp) }
                                    }
                                    if (pingSamples.size >= 2) {
                                        SparklineChart(pingSamples, NetAmber, maxOverride = (pingSamples.maxOrNull() ?: 50f) * 1.25f, modifier = Modifier.fillMaxWidth().height(95.dp))
                                        Text(
                                            "Min ${"%.1f".format(pingSamples.minOrNull() ?: 0f)} ms · Avg ${"%.1f".format(pingSamples.average())} ms · Max ${"%.1f".format(pingSamples.maxOrNull() ?: 0f)} ms",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = NetAmber,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    3 -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(ports) { row ->
                            Surface(color = NetCard, shape = RoundedCornerShape(7.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(row, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = NetText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (connectTarget != null) {
        val target = connectTarget!!
        Dialog(onDismissRequest = { connectTarget = null }) {
            Surface(color = NetPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.width(380.dp).border(1.dp, NetBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Connect to ${target.ssid}", fontWeight = FontWeight.Bold, color = NetText)
                    if (!target.security.equals("Open", true)) {
                        OutlinedTextField(
                            value = wifiPassword,
                            onValueChange = { wifiPassword = it },
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { connectTarget = null }) { Text("Cancel") }
                        Button(onClick = {
                            val pw = if (target.security.equals("Open", true)) null else wifiPassword
                            connectTarget = null
                            scope.launch {
                                localMsg = "Connecting to ${target.ssid}…"
                                val (_, msg) = withContext(Dispatchers.IO) { LinuxNetworkEngine.connectWifi(target.ssid, pw) }
                                localMsg = msg
                                caps = withContext(Dispatchers.IO) { LinuxNetworkEngine.probe() }
                                wifiList = withContext(Dispatchers.IO) { LinuxNetworkEngine.scanWifi() }
                            }
                        }) { Text("Connect") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignalBars(signal: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        listOf(20, 45, 70, 90).forEachIndexed { idx, threshold ->
            val lit = signal >= threshold
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((6 + idx * 4).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (lit) NetEmerald else Color.White.copy(alpha = 0.14f)),
            )
        }
    }
}
