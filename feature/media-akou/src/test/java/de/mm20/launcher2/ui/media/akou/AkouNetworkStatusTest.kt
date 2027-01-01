package de.mm20.launcher2.ui.media.akou

import org.junit.Assert.assertEquals
import org.junit.Test

class AkouNetworkStatusTest {
    @Test fun noActiveInternetNetworkIsOffline() {
        assertEquals(AkouNetworkStatus.Offline, classifyAkouNetwork(false, false, false))
        assertEquals(AkouNetworkStatus.Offline, classifyAkouNetwork(true, false, false))
    }

    @Test fun unverifiedNetworkIsNotReportedAsOnlineOrBlockedAsOffline() {
        assertEquals(AkouNetworkStatus.Unverified, classifyAkouNetwork(true, true, false))
    }

    @Test fun validatedNetworkIsOnlyALocalOnlineSignal() {
        assertEquals(AkouNetworkStatus.Online, classifyAkouNetwork(true, true, true))
    }
}
