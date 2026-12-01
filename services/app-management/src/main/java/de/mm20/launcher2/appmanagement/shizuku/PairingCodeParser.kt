package de.mm20.launcher2.appmanagement.shizuku

/** Never join separate labels: IP addresses and ports are not pairing codes. */
internal object PairingCodeParser {
    private val code = Regex("^[0-9]{3}\\s?[0-9]{3}$")
    fun extract(texts: List<String>): String? = texts.asSequence().map(String::trim)
        .firstOrNull { code.matches(it) }?.filter { it in '0'..'9' }

    /** ColorOS / AOSP / TV Settings packages that host the pairing dialog. */
    fun hostsPairingDialog(packageName: String?): Boolean {
        val name = packageName ?: return false
        return name.contains("settings", ignoreCase = true)
    }

    fun looksLikePairingDialog(text: String): Boolean {
        val t = text.lowercase()
        val greek = t.contains("κωδικ") && (
            t.contains("συζευξ") || t.contains("ζευξ") || t.contains("σύζευξ") ||
                t.contains("ζεύξ") || t.contains("συσκευ")
            )
        return t.contains("pairing code") ||
            t.contains("pair with device") ||
            t.contains("pair device with pairing") ||
            t.contains("wifi pairing") ||
            t.contains("wi-fi pairing") ||
            t.contains("pairing-code") ||
            t.contains("wireless debugging") ||
            t.contains("kopplungscode") ||
            t.contains("code d'association") ||
            t.contains("codigo de emparej") ||
            t.contains("código de emparej") ||
            t.contains("codice di associ") ||
            greek
    }
}
