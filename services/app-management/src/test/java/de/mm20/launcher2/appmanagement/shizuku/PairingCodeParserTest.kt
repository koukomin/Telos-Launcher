package de.mm20.launcher2.appmanagement.shizuku

import org.junit.Assert.*
import org.junit.Test

class PairingCodeParserTest {
    @Test fun acceptsStandaloneCodesIncludingLeadingZeros() {
        assertEquals("012345", PairingCodeParser.extract(listOf("Wi-Fi pairing code", "012345")))
        assertEquals("012345", PairingCodeParser.extract(listOf(" 012 345 ")))
    }
    @Test fun neverBuildsACodeFromAddressesOrOtherLabels() {
        assertNull(PairingCodeParser.extract(listOf("192.168.12.34:12345", "123", "456")))
        assertNull(PairingCodeParser.extract(listOf("1234567", "12345", "IP address: 123456")))
    }

    @Test fun hostsColorOsAndAospSettingsPackages() {
        assertTrue(PairingCodeParser.hostsPairingDialog("com.android.settings"))
        assertTrue(PairingCodeParser.hostsPairingDialog("com.oplus.wirelesssettings"))
        assertTrue(PairingCodeParser.hostsPairingDialog("com.android.tv.settings"))
        assertFalse(PairingCodeParser.hostsPairingDialog("com.android.chrome"))
        assertFalse(PairingCodeParser.hostsPairingDialog(null))
    }

    @Test fun recognizesGreekAndEnglishPairingCopy() {
        assertTrue(PairingCodeParser.looksLikePairingDialog("Wi-Fi pairing code"))
        assertTrue(PairingCodeParser.looksLikePairingDialog("Κωδικός σύζευξης"))
        assertTrue(PairingCodeParser.looksLikePairingDialog("Pair device with pairing code"))
        assertFalse(PairingCodeParser.looksLikePairingDialog("IP address and port"))
    }

    @Test fun pairDeviceRowMatchesSettingsActionNotTheSixDigitCode() {
        assertTrue(WirelessDebuggingNavigator.looksLikePairDeviceRow("Pair device with pairing code"))
        assertTrue(WirelessDebuggingNavigator.looksLikePairDeviceRow("Σύζευξη συσκευής με κωδικό σύζευξης"))
        assertFalse(WirelessDebuggingNavigator.looksLikePairDeviceRow("012345"))
        assertTrue(WirelessDebuggingNavigator.pairingDialogOpen(listOf("Wi-Fi pairing code", "012345")))
        assertFalse(WirelessDebuggingNavigator.pairingDialogOpen(listOf("Wireless debugging")))
    }
}
