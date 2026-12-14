package de.mm20.launcher2.network.impl

import de.mm20.launcher2.network.api.ConnectionLogEntry
import de.mm20.launcher2.network.api.DecisionReason
import de.mm20.launcher2.network.api.DnsLogEntry
import de.mm20.launcher2.network.api.LogFilter
import de.mm20.launcher2.network.api.Protocol
import de.mm20.launcher2.network.api.Verdict
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogMatcherTest {
    private val dns = DnsLogEntry(timeMs = 10, uid = 101234, domain = "Example.COM", type = 1,
        answers = listOf("1.1.1.1", "2.2.2.2"), blocked = true)
    private val connection = ConnectionLogEntry(flowId = "flow", timeMs = 10, uid = 101234,
        protocol = Protocol.Tcp, destIp = "203.0.113.1", destPort = 443,
        domain = "Example.COM", verdict = Verdict.Block, reason = DecisionReason.Default)
    private fun matcher(filter: LogFilter) = LogMatcher(filter) { "Example App" }

    @Test fun matchesDomainAddressAnswerAndAppNameIgnoringCase() {
        assertTrue(matcher(LogFilter(query = "  EXAMPLE.com ")).matches(dns))
        assertTrue(matcher(LogFilter(query = "  EXAMPLE.com ")).matches(connection))
        assertTrue(matcher(LogFilter(query = "113.1")).matches(connection))
        assertTrue(matcher(LogFilter(query = "1,2.2")).matches(dns))
        assertTrue(matcher(LogFilter(query = "APP")).matches(dns))
        assertTrue(matcher(LogFilter(query = "APP")).matches(connection))
        assertFalse(matcher(LogFilter(query = "missing")).matches(dns))
    }

    @Test fun appliesTimeBlockAndCrossProfileAppIdFilters() {
        val accepted = LogFilter(sinceMs = 10, blocked = true, appId = 1234)
        assertTrue(matcher(accepted).matches(dns))
        assertTrue(matcher(accepted).matches(connection))
        assertFalse(matcher(accepted.copy(sinceMs = 11)).matches(dns))
        assertFalse(matcher(accepted.copy(blocked = false)).matches(connection))
        assertFalse(matcher(accepted.copy(appId = 42)).matches(connection))
        assertFalse(matcher(accepted).matches(dns.copy(uid = -1)))
    }

    @Test fun blankAndDomainQueriesDoNotReadDnsAnswersOrAppLabel() {
        val unreadable = object : AbstractList<String>() {
            override val size = 1
            override fun get(index: Int): String = error("answers should not be read")
        }
        val entry = dns.copy(answers = unreadable)
        val noLabel: (Int) -> String = { error("label should not be read") }
        assertTrue(LogMatcher(LogFilter(query = "  "), noLabel).matches(entry))
        assertTrue(LogMatcher(LogFilter(query = "EXAMPLE"), noLabel).matches(entry))
        assertFalse(LogMatcher(LogFilter(query = "other", blocked = false), noLabel).matches(entry))
    }
}
