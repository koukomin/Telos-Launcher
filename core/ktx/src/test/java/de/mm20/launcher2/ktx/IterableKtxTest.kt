package de.mm20.launcher2.ktx

import org.junit.Assert.assertEquals
import org.junit.Test

class IterableKtxTest {
    @Test fun flatMapNotNullSkipsNullResults() {
        val input = listOf(1, 2, 3)
        assertEquals(
            listOf(1, 1, 3, 3),
            input.flatMapNotNull { if (it % 2 == 0) null else listOf(it, it) },
        )
        assertEquals(emptyList<Int>(), input.flatMapNotNull<Int, Int> { null })
    }

    @Test fun toMultiMapGroupsValuesByKey() {
        val pairs = listOf("a" to 1, "b" to 2, "a" to 3)
        assertEquals(mapOf("a" to listOf(1, 3), "b" to listOf(2)), pairs.toMultiMap())
        assertEquals(emptyMap<String, List<Int>>(), emptyList<Pair<String, Int>>().toMultiMap())
    }
}
