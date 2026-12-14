package de.mm20.launcher2.ui.fit

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FitMealTransactionsTest {
    private fun meal(id: String) = LoggedMeal(
        id = id, name = id, calories = 10, protein = 1f, carbs = 2f, fat = 0f,
        category = "snack", day = "2026-12-14",
    )

    @Test
    fun simultaneousAppAndWidgetEditsKeepBothAdditionsAndDeletion() {
        var stored = listOf(meal("remove"), meal("keep"))
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(5)
        try {
            val additions = (1..4).map { source ->
                pool.submit {
                    start.await()
                    repeat(50) { i ->
                        FitMealTransactions.update({ stored }, { stored = it }) { current ->
                            Thread.yield()
                            current + meal("$source-$i")
                        }
                    }
                }
            }
            val deletion = pool.submit {
                start.await()
                FitMealTransactions.update({ stored }, { stored = it }) { current -> current.filterNot { it.id == "remove" } }
            }
            start.countDown()
            (additions + deletion).forEach { it.get(10, TimeUnit.SECONDS) }
            assertEquals(201, stored.size)
            assertEquals(201, stored.map { it.id }.toSet().size)
            assertFalse(stored.any { it.id == "remove" })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun unchangedDiaryDoesNotWrite() {
        val stored = listOf(meal("keep"))
        var writes = 0
        assertEquals(stored, FitMealTransactions.update({ stored }, { writes++ }) { it })
        assertEquals(0, writes)
    }
}
