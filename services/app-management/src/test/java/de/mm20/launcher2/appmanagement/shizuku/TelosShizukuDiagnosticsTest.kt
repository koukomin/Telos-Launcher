package de.mm20.launcher2.appmanagement.shizuku

import org.junit.Assert.assertEquals
import org.junit.Test

class TelosShizukuDiagnosticsTest {
    @Test
    fun serverEvidenceKeepsKnownCausesButNeverCopiesRawLines() {
        val log = """
            12-11 20:10:01.234 server(124): system service appops is gone; this process cannot go on
            12-11 20:10:01.235 server(124): arbitrary shell or pairing output
            12-11 20:10:01.236 server(124): the main thread has not answered for 60032 ms
            12-11 20:10:01.237 server(124): system service not-a-known-service is gone; this process cannot go on
        """.trimIndent()
        assertEquals(
            listOf(
                "12-11 20:10:01.234 SERVER_SYSTEM_SERVICE_GONE appops",
                "12-11 20:10:01.236 SERVER_MAIN_THREAD_TIMEOUT",
            ),
            TelosShizukuDiagnostics.serverEvents(log).toList(),
        )
    }
}
