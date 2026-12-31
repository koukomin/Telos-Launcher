package de.mm20.launcher2.ui.sync

import org.junit.Assert.*
import org.junit.Test

class SyncFailureTest {
    @Test fun classifiesWithoutExposingProviderMessages() {
        assertEquals(SyncFailure.FOLDER, syncFailure(runCatching { Output(3, "secret").checked() }.exceptionOrNull()!!))
        assertEquals(SyncFailure.PASSWORD, syncFailure(javax.crypto.AEADBadTagException()))
        assertEquals(SyncFailure.NETWORK, syncFailure(java.net.UnknownHostException("private")))
        assertEquals(SyncFailure.ACCESS, syncFailure(SecurityException("private")))
        assertEquals(SyncFailure.INPUT, syncFailure(IllegalArgumentException("private")))
        assertEquals(SyncFailure.GENERIC, syncFailure(IllegalStateException("private")))
        assertEquals(SyncFailure.HISTORY, syncStatusFailure("⚠:HISTORY"))
        assertEquals(SyncFailure.GENERIC, syncStatusFailure("⚠"))
        assertNull(SyncProblem(SyncFailure.ACCESS).message)
    }
}
