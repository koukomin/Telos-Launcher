package de.mm20.launcher2.data.comms

import org.junit.Assert.*
import org.junit.Test

class CallLogDeletionTest {
    @Test fun boundedDeletionIncludesOnlyTheRequestedTimes() {
        val calls = mutableListOf(99L, 100L, 150L, 200L, 201L)
        val deleted = deleteCallLogBetween(100, 200) { selection, args ->
            assertEquals("date >= ? AND date <= ?", selection)
            assertArrayEquals(arrayOf("100", "200"), args)
            val before = calls.size
            calls.removeAll { it >= args[0].toLong() && it <= args[1].toLong() }
            before - calls.size
        }
        assertEquals(3, deleted)
        assertEquals(listOf(99L, 201L), calls)
    }

    @Test fun allTimeStopsAtTheConfirmationTime() {
        deleteCallLogBetween(null, 200) { selection, args ->
            assertEquals("date <= ?", selection)
            assertArrayEquals(arrayOf("200"), args)
            0
        }
    }

    @Test fun providerFailureIsNotReportedAsSuccess() {
        assertThrows(SecurityException::class.java) {
            deleteCallLogBetween(null, 200) { _, _ -> throw SecurityException() }
        }
        assertThrows(IllegalArgumentException::class.java) {
            deleteCallLogBetween(201, 200) { _, _ -> fail("provider called"); 0 }
        }
    }
    @Test fun deletesMoreThanFiveThousandMatchesInBoundedBatches() {
        val ids = (1L..5_123L).toList()
        val seen = mutableListOf<Long>()
        val count = deleteCallLogIds(ids) { selection, args ->
            assertTrue(selection.startsWith("_id IN ("))
            assertTrue(args.size <= 100)
            seen += args.map(String::toLong)
            args.size
        }
        assertEquals(ids.size, count)
        assertEquals(ids, seen)
    }

    @Test fun contactDeletionReportsPartialBatchFailure() {
        var calls = 0
        assertThrows(SecurityException::class.java) {
            deleteCallLogIds((1L..201L).toList()) { _, args ->
                calls++
                if (calls == 2) throw SecurityException()
                args.size
            }
        }
        assertEquals(2, calls)
    }

}
