package de.mm20.launcher2.network.tailscale

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL

data class TailscalePeer(
    val name: String,
    val dnsName: String,
    val ips: List<String>,
    val online: Boolean,
    val os: String,
    val exitNode: Boolean,
    val tags: List<String>,
)

data class TailscaleSnapshot(
    val installed: Boolean,
    val running: Boolean,
    val selfIp: String?,
    val selfDns: String?,
    val peers: List<TailscalePeer>,
    val note: String? = null,
)

/**
 * Manages the official Tailscale Android client (com.tailscale.ipn).
 * INVARIANT: Telos never starts its own Tailscale VPN; connect/disconnect use Tailscale intents.
 */
class TailscaleController(private val context: Context) {
    fun installed(): Boolean = runCatching {
        context.packageManager.getPackageInfo(PKG, 0)
        true
    }.getOrDefault(false)

    suspend fun snapshot(): TailscaleSnapshot = withContext(Dispatchers.IO) {
        val installed = installed()
        val ips = tailscaleAddresses()
        val running = ips.isNotEmpty()
        val json = if (running) fetchStatusJson() else null
        val parsed = json?.let { parseStatusJson(it) }
        TailscaleSnapshot(
            installed = installed,
            running = running,
            selfIp = parsed?.selfIp ?: ips.firstOrNull(),
            selfDns = parsed?.selfDns,
            peers = parsed?.peers.orEmpty(),
            note = when {
                !installed -> "missing-app"
                !running -> "offline"
                parsed == null -> "no-api"
                else -> null
            },
        )
    }

    fun connect() = send(ACTION_CONNECT)

    fun disconnect() = send(ACTION_DISCONNECT)

    fun useExitNode() = send(ACTION_EXIT)

    fun openApp() {
        val launch = context.packageManager.getLaunchIntentForPackage(PKG) ?: Intent().setClassName(PKG, "$PKG.MainActivity")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launch) }.onFailure { /* launched via CONNECT intents when possible */ }
    }

    fun copy(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("tailscale", text))
    }

    private fun send(action: String) {
        val intent = Intent(action).setPackage(PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openApp()
        } catch (_: Exception) {
            openApp()
        }
    }

    companion object {
        const val PKG = "com.tailscale.ipn"
        const val ACTION_CONNECT = "com.tailscale.ipn.CONNECT_VPN"
        const val ACTION_DISCONNECT = "com.tailscale.ipn.DISCONNECT_VPN"
        const val ACTION_EXIT = "com.tailscale.ipn.USE_EXIT_NODE"

        /** Tailscale CGNAT 100.64.0.0/10 */
        fun isTailscaleV4(host: String): Boolean {
            val p = host.split('.')
            if (p.size != 4) return false
            val a = p[0].toIntOrNull() ?: return false
            val b = p[1].toIntOrNull() ?: return false
            return a == 100 && b in 64..127
        }

        fun parseStatusJson(raw: String): ParsedStatus? = runCatching {
            val o = JSONObject(raw)
            val self = o.optJSONObject("Self") ?: o.optJSONObject("self")
            val selfIps = jsonStringList(self?.opt("TailscaleIPs") ?: self?.opt("TailscaleIps"))
            val selfDns = self?.optString("DNSName").orEmpty().trimEnd('.').ifBlank { null }
            val peers = mutableListOf<TailscalePeer>()
            val peerObj = o.optJSONObject("Peer") ?: o.optJSONObject("peer")
            val names = peerObj?.names()
            if (names != null) {
                for (i in 0 until names.length()) {
                    val p = peerObj.optJSONObject(names.optString(i)) ?: continue
                    val dns = p.optString("DNSName").orEmpty()
                    peers += TailscalePeer(
                        name = p.optString("HostName").ifBlank { dns.substringBefore('.') },
                        dnsName = dns.trimEnd('.'),
                        ips = jsonStringList(p.opt("TailscaleIPs") ?: p.opt("TailscaleIps")),
                        online = p.optBoolean("Online") || p.optBoolean("Active"),
                        os = p.optString("OS"),
                        exitNode = p.optBoolean("ExitNode") || p.optBoolean("ExitNodeOption"),
                        tags = jsonStringList(p.opt("Tags")),
                    )
                }
            }
            ParsedStatus(selfIps.firstOrNull(), selfDns, peers.sortedBy { it.name.lowercase() })
        }.getOrNull()

        data class ParsedStatus(val selfIp: String?, val selfDns: String?, val peers: List<TailscalePeer>)

        private fun jsonStringList(value: Any?): List<String> {
            val arr = value as? org.json.JSONArray ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }
    }

    private fun tailscaleAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().flatMap { ni ->
            ni.inetAddresses.toList().mapNotNull { addr ->
                val host = (addr as? Inet4Address)?.hostAddress ?: return@mapNotNull null
                host.takeIf { isTailscaleV4(it) }
            }
        }.distinct()
    }.getOrDefault(emptyList())

    private fun fetchStatusJson(): String? {
        val urls = listOf(
            "http://100.100.100.100/localapi/v0/status",
            "http://127.0.0.1:41112/localapi/v0/status",
        )
        for (u in urls) {
            val body = runCatching {
                val c = URL(u).openConnection() as HttpURLConnection
                c.connectTimeout = 1500
                c.readTimeout = 2000
                c.setRequestProperty("User-Agent", "TelosLauncher")
                c.setRequestProperty("Tailscale-Cap", "1")
                try {
                    if (c.responseCode !in 200..299) return@runCatching null
                    c.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    c.disconnect()
                }
            }.getOrNull()
            if (!body.isNullOrBlank() && body.trimStart().startsWith("{")) return body
        }
        return null
    }
}
