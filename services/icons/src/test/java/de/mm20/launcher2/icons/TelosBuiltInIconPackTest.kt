package de.mm20.launcher2.icons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelosBuiltInIconPackTest {

    @Test
    fun builtInPack_coversPopularGlobalAndGreekApps() {
        assertTrue(TelosBuiltInIconPack.supportedPackageCount() >= 30)
        assertNotNull(TelosBuiltInIconPack.specForPackage("com.whatsapp"))
        assertNotNull(TelosBuiltInIconPack.specForPackage("gr.gov.wallet"))
        assertNotNull(TelosBuiltInIconPack.specForPackage("com.e_food.android"))
        assertEquals("VPN", TelosBuiltInIconPack.specForPackage("com.surfshark.vpnclient.android")?.category)
    }
}
