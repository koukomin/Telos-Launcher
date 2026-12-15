package de.mm20.launcher2.data.comms

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ContactAggregationPlanTest {
    @Test fun linksEveryRawRecordFromEachSelectedContact() {
        val links = contactAggregationPlan(listOf(listOf(10L, 11L), listOf(20L, 21L), listOf(30L)))
        assertEquals(listOf(10L to 11L, 10L to 20L, 10L to 21L, 10L to 30L), links)
    }

    @Test fun refusesMissingOrOverlappingRecords() {
        assertNull(contactAggregationPlan(listOf(listOf(10L), emptyList())))
        assertNull(contactAggregationPlan(listOf(listOf(10L), listOf(10L))))
        assertNull(contactAggregationPlan(listOf(listOf(10L), listOf(0L))))
    }

    @Test fun mergeAllReloadsOverlappingGroupsWhenContactIdsChange() = runBlocking {
        var groups = listOf(listOf(1L, 2L), listOf(1L, 3L))
        val merged = mutableListOf<List<Long>>()
        val count = mergeRefreshedGroups(
            find = { groups }, id = { it }, merge = {
                merged += it
                groups = if (merged.size == 1) listOf(listOf(4L, 3L)) else emptyList()
                true
            },
        )
        assertEquals(2, count)
        assertEquals(listOf(listOf(1L, 2L), listOf(4L, 3L)), merged)
    }

    @Test fun mergeAllDoesNotRepeatAnUnchangedOrFailedGroup() = runBlocking {
        var calls = 0
        val count = mergeRefreshedGroups(find = { listOf(listOf(1L, 2L)) }, id = { it }, merge = { calls++; false })
        assertEquals(0, count)
        assertEquals(1, calls)
    }
}
