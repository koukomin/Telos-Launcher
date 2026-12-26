package de.mm20.launcher2.network.impl.wg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WgProviderPresetsTest {

    private val validKeyA = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    private val validKeyB = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="

    @Test
    fun validatesSurfsharkConfAndDetectsProvider() {
        val conf = """
            [Interface]
            PrivateKey = $validKeyA
            Address = 10.14.0.2/16
            DNS = 162.252.172.57

            [Peer]
            PublicKey = $validKeyB
            AllowedIPs = 0.0.0.0/0
            Endpoint = gr-ath.prod.surfshark.com:51820
        """.trimIndent()

        val result = WgProviderPresets.validateConfText(conf)
        assertTrue(result is WgConfValidationResult.Valid)
        val valid = result as WgConfValidationResult.Valid
        assertEquals(WgProvider.Surfshark, valid.provider)
        assertEquals("Surfshark · gr-ath", valid.suggestedName)
        assertEquals(listOf("162.252.172.57"), valid.dns)
    }

    @Test
    fun validatesProtonVpnConfAndAppliesDnsOverride() {
        val conf = """
            # Proton VPN WireGuard
            [Interface]
            PrivateKey = $validKeyA
            Address = 10.2.0.2/32
            DNS = 10.2.0.1

            [Peer]
            PublicKey = $validKeyB
            AllowedIPs = 0.0.0.0/0
            Endpoint = 185.159.157.1:51820
        """.trimIndent()

        val result = WgProviderPresets.validateConfText(conf)
        assertTrue(result is WgConfValidationResult.Valid)
        assertEquals(WgProvider.ProtonVpn, (result as WgConfValidationResult.Valid).provider)

        val overridden = WgProviderPresets.applyDnsOverride(conf, "45.90.28.0")
        assertTrue(overridden.contains("DNS = 45.90.28.0"))
        assertTrue(!overridden.contains("DNS = 10.2.0.1"))
    }

    @Test
    fun rejectsMalformedConfigsWithSpecificReasons() {
        assertEquals(
            WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.Empty),
            WgProviderPresets.validateConfText("   "),
        )
        assertEquals(
            WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.MissingInterface),
            WgProviderPresets.validateConfText("[Peer]\nPublicKey = $validKeyB"),
        )
        assertEquals(
            WgConfValidationResult.Invalid(WgConfValidationResult.Invalid.Reason.InvalidPrivateKey),
            WgProviderPresets.validateConfText("[Interface]\nPrivateKey = badkey\nAddress = 10.0.0.2/32\n[Peer]\nPublicKey = $validKeyB"),
        )
    }
}
