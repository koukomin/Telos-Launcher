package de.mm20.launcher2.appmanagement.shizuku

/**
 * Labels and actions on Developer options / Wireless debugging that accessibility may click.
 * Pairing-dialog detection stays in [PairingCodeParser].
 */
internal object WirelessDebuggingNavigator {
    val pairDeviceResourceNames = listOf(
        "adb_pair_method_code_title",
        "pair_device_with_pairing_code",
        "wifi_debugging_pair_device_title",
        "adb_wireless_pair_device",
    )
    val wirelessToggleResourceNames = listOf(
        "enable_adb_wireless",
        "adb_wireless_settings",
        "wifi_debugging_title",
    )

    fun looksLikePairDeviceRow(text: String): Boolean {
        val t = text.lowercase().trim()
        if (t.isEmpty()) return false
        if (PairingCodeParser.extract(listOf(text)) != null) return false
        val greek = t.contains("κωδικ") && (t.contains("συζευξ") || t.contains("ζευξ") || t.contains("συσκευ"))
        return t.contains("pair device with pairing") ||
            t.contains("pair with pairing code") ||
            t.contains("pair device using pairing") ||
            t.contains("pairing code") && t.contains("pair") && t.length < 80 ||
            t.contains("gerät mit kopplungscode") ||
            t.contains("apparier") && t.contains("code") ||
            t.contains("emparejar") && t.contains("código") ||
            t.contains("associare") && t.contains("codice") ||
            greek
    }

    fun pairingDialogOpen(texts: List<String>): Boolean {
        if (texts.none { PairingCodeParser.looksLikePairingDialog(it) }) return false
        return PairingCodeParser.extract(texts) != null
    }
}
