package de.mm20.launcher2.ui.sync

import de.mm20.launcher2.ui.desktopsync.DesktopLanPairClient
import org.junit.Assert.assertEquals
import org.junit.Test

class PairingPayloadTest {
    @Test fun editedFieldsOverridePastedUriAndKeepItsTls() {
        val uri = DesktopLanPairClient.buildUri("ABCD2345", "192.168.1.5", 17890, tls = true)
        assertEquals(
            DesktopLanPairClient.PairPayload("EFGH6789", "192.168.1.10", 19000, tls = true),
            pairingPayload(uri, " 192.168.1.10 ", "19000", "efgh6789"),
        )
    }

    @Test fun manualEntryKeepsExistingNormalizationAndPortFallback() {
        assertEquals(
            DesktopLanPairClient.PairPayload("ABCD2345", "10.0.0.2", DesktopLanPairClient.DEFAULT_PORT),
            pairingPayload("", " 10.0.0.2 ", "", "abcd2345"),
        )
    }

    @Test fun unchangedUriFieldsPreservePayload() {
        val uri = DesktopLanPairClient.buildUri("ABCD2345", "192.168.1.5", 17890, tls = true)
        val parsed = requireNotNull(DesktopLanPairClient.parseUri(uri))
        assertEquals(parsed, pairingPayload(uri, parsed.host, parsed.port.toString(), parsed.code))
    }
}
