package de.mm20.launcher2.ui.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class DnsPreset(val id: String, val label: String, val dotHost: String, val dohUrl: String) {
    Quad9("quad9", "Quad9 (Security)", "dns.quad9.net", "https://dns.quad9.net/dns-query"),
    Cloudflare("cloudflare", "Cloudflare (1.1.1.1)", "1dot1dot1dot1.cloudflare-dns.com", "https://cloudflare-dns.com/dns-query"),
    AdGuard("adguard", "AdGuard (Ad-blocking)", "dns.adguard-dns.com", "https://dns.adguard-dns.com/dns-query"),
    Mullvad("mullvad", "Mullvad (Privacy)", "dns.mullvad.net", "https://dns.mullvad.net/dns-query"),
    NextDns("nextdns", "NextDNS", "dns.nextdns.io", "https://dns.nextdns.io"),
}

enum class NetworkProfile(val id: String, val label: String) {
    HomeWifi("home_wifi", "Home Wi-Fi"),
    MobileDataSaver("mobile_saver", "Mobile Data Saver"),
    StrictPrivacy("strict_privacy", "Strict Privacy"),
    TravelRoaming("travel_roaming", "Travel / Roaming"),
}

/**
 * Manages temporary per-app firewall allow windows (e.g., "Allow for 10 min")
 * and DNS/profile presets for Telos Network.
 */
object NetworkPowerTools {
    private val _tempAllowedUntilMs = MutableStateFlow<Map<String, Long>>(emptyMap())
    val tempAllowedUntilMs: StateFlow<Map<String, Long>> = _tempAllowedUntilMs.asStateFlow()

    fun allowTemporarily(packageName: String, durationMinutes: Int = 10, nowMs: Long = System.currentTimeMillis()) {
        val expiresAt = nowMs + durationMinutes.coerceAtLeast(1) * 60_000L
        _tempAllowedUntilMs.update { it + (packageName to expiresAt) }
    }

    fun revokeTemporaryAllow(packageName: String) {
        _tempAllowedUntilMs.update { it - packageName }
    }

    fun isTemporarilyAllowed(packageName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = _tempAllowedUntilMs.value[packageName] ?: return false
        return nowMs < until
    }

    fun remainingSeconds(packageName: String, nowMs: Long = System.currentTimeMillis()): Long {
        val until = _tempAllowedUntilMs.value[packageName] ?: return 0L
        return ((until - nowMs) / 1000L).coerceAtLeast(0L)
    }
}
