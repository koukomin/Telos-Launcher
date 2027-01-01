package de.mm20.launcher2.ktx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListKtxTest {
    @Test fun randomElementOrNullOnEmptyList() {
        assertNull(emptyList<Int>().randomElementOrNull())
        assertEquals(1, listOf(1).randomElement())
        assertTrue(listOf(1, 2, 3).randomElementOrNull()!! in 1..3)
    }

    @Test(expected = IndexOutOfBoundsException::class)
    fun randomElementOnEmptyListThrows() {
        emptyList<Int>().randomElement()
    }

    @Test fun ifNullOrEmptyFallsBackOnlyWhenNeeded() {
        val fallback = listOf(9)
        assertEquals(fallback, (null as List<Int>?).ifNullOrEmpty { fallback })
        assertEquals(fallback, emptyList<Int>().ifNullOrEmpty { fallback })
        assertEquals(listOf(1), listOf(1).ifNullOrEmpty { fallback })
    }

    @Test fun distinctByEqualityKeepsFirstOfEachGroup() {
        val input = listOf("a", "A", "b", "B", "c")
        assertEquals(
            listOf("a", "b", "c"),
            input.distinctByEquality { x, y -> x.equals(y, ignoreCase = true) },
        )
        assertEquals(listOf("a"), listOf("a").distinctByEquality { _, _ -> true })
    }
}
