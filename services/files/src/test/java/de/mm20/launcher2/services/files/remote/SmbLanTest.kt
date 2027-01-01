package de.mm20.launcher2.services.files.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class SmbLanTest {

    @Test fun parseHostPlainAndShare() {
        assertEquals("nas" to "", SmbLan.parseHost("nas"))
        assertEquals("nas" to "media", SmbLan.parseHost("nas/media"))
        assertEquals("192.168.1.10" to "media", SmbLan.parseHost("192.168.1.10/media/extra"))
        assertEquals("nas" to "media", SmbLan.parseHost("  nas:445/media  "))
    }

    @Test fun parseHostSchemeIsCaseInsensitive() {
        assertEquals("nas" to "media", SmbLan.parseHost("smb://nas/media"))
        assertEquals("nas" to "media", SmbLan.parseHost("SMB://nas/media"))
        // Regression: mixed-case scheme used to survive into the host name.
        assertEquals("nas" to "media", SmbLan.parseHost("Smb://nas/media"))
    }
}
