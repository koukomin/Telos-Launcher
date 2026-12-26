package de.mm20.launcher2.network.impl.wg

enum class WgProvider(val displayName: String) {
    Surfshark("Surfshark"),
    ProtonVpn("Proton VPN"),
    Generic("WireGuard"),
}

sealed interface WgConfValidationResult {
    data class Valid(
        val provider: WgProvider,
        val suggestedName: String,
        val endpoint: String?,
        val dns: List<String>,
    ) : WgConfValidationResult

    data class Invalid(val reason: Reason) : WgConfValidationResult {
        enum class Reason {
            Empty,
            MissingInterface,
            MissingPeer,
            MissingPrivateKey,
            InvalidPrivateKey,
            MissingAddress,
            MissingPublicKey,
            InvalidPublicKey,
            InvalidEndpoint,
        }
    }
}

/** Provider detection, validation, and DNS override helpers for Surfshark & ProtonVPN `.conf` files. */
object WgProviderPresets {
    private val sectionRegex = Regex("""^\s*\[(\w+)]\s*$""")

    fun detectProvider(confText: String): WgProvider {
        val lower = confText.lowercase()
        return when {
            lower.contains("surfshark") -> WgProvider.Surfshark
            lower.contains("proton") || lower.contains("10.2.0.2/32") -> WgProvider.ProtonVpn
            else -> WgProvider.Generic
        }
    }

    fun validateConfText(confText: String): WgConfValidationResult {
        if (confText.isBlank()) return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.Empty)
        var section = ""
        var hasInterface = false
        var hasPeer = false
        var privateKey: String? = null
        var address: String? = null
        var publicKey: String? = null
        var endpoint: String? = null
        val dns = mutableListOf<String>()

        for (rawLine in confText.lineSequence()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val secMatch = sectionRegex.matchEntire(line)
            if (secMatch != null) {
                section = secMatch.groupValues[1].lowercase()
                if (section == "interface") hasInterface = true
                if (section == "peer") hasPeer = true
                continue
            }
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim().lowercase()
            val value = line.substring(eq + 1).trim()
            when (section) {
                "interface" -> when (key) {
                    "privatekey" -> privateKey = value
                    "address" -> address = value
                    "dns" -> dns += value.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                }
                "peer" -> when (key) {
                    "publickey" -> publicKey = value
                    "endpoint" -> endpoint = value
                }
            }
        }

        if (!hasInterface) return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.MissingInterface)
        if (!hasPeer) return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.MissingPeer)
        if (privateKey.isNullOrBlank()) return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.MissingPrivateKey)
        if (!WgValidator.isValidKey(privateKey)) return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.InvalidPrivateKey)
        if (address.isNullOrBlank()) return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.MissingAddress)
        if (publicKey.isNullOrBlank()) return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.MissingPublicKey)
        if (!WgValidator.isValidKey(publicKey)) return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.InvalidPublicKey)
        if (endpoint != null && !WgValidator.isValidEndpoint(endpoint)) {
            return WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.InvalidEndpoint)
        }

        val provider = detectProvider(confText)
        val hostPart = endpoint?.substringBefore(':')?.takeIf { it.isNotBlank() }
        val suggested = when (provider) {
            WgProvider.Surfshark -> hostPart?.let { "Surfshark · ${it.substringBefore('.')}" } ?: "Surfshark WireGuard"
            WgProvider.ProtonVpn -> hostPart?.let { "Proton VPN · $it" } ?: "Proton VPN WireGuard"
            WgProvider.Generic -> hostPart ?: "WireGuard"
        }.take(WgValidator.MAX_NAME)

        return WgConfValidationResult.Valid(
            provider = provider,
            suggestedName = suggested,
            endpoint = endpoint,
            dns = dns,
        )
    }

    /** Replaces or inserts `DNS = <customDns>` inside `[Interface]` when [customDns] is non-blank. */
    fun applyDnsOverride(confText: String, customDns: String?): String {
        val override = customDns?.trim()?.takeIf { it.isNotEmpty() } ?: return confText
        val lines = confText.lines().toMutableList()
        var inInterface = false
        var replaced = false
        var interfaceEndIndex = -1

        for (i in lines.indices) {
            val trimmed = lines[i].substringBefore('#').trim()
            val sec = sectionRegex.matchEntire(trimmed)?.groupValues?.get(1)?.lowercase()
            if (sec != null) {
                if (inInterface && interfaceEndIndex == -1) interfaceEndIndex = i
                inInterface = (sec == "interface")
                continue
            }
            if (inInterface && trimmed.lowercase().startsWith("dns") && trimmed.contains('=')) {
                lines[i] = "DNS = $override"
                replaced = true
            }
        }
        if (!replaced) {
            val insertAt = if (interfaceEndIndex >= 0) interfaceEndIndex else lines.size
            lines.add(insertAt, "DNS = $override")
        }
        return lines.joinToString("\n")
    }
}
