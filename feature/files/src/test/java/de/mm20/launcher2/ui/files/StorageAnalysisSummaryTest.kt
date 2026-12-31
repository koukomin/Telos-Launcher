package de.mm20.launcher2.ui.files

import de.mm20.launcher2.helper.StorageAnalysis
import java.io.File
import java.util.concurrent.CancellationException
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class StorageAnalysisSummaryTest {
    @Test fun summaryMatchesOriginalGroupingAndStableLargestOrder() {
        val random = Random(73)
        val extensions = listOf("jpg", "mp3", "pdf", "zip", "kt", "unknown")
        repeat(100) {
            val files = List(random.nextInt(0, 80)) { i ->
                StorageAnalysis.Record(File("item$i.${extensions.random(random)}"), random.nextLong(0, 8), 0)
            }
            val result = StorageAnalysis.Result(files, 2, 0, false)
            val expectedCategories = files.groupBy { FileKind.of(it.file.name, false) }.entries
                .sortedByDescending { it.value.sumOf { record -> record.size } }
                .map { it.key to it.value.sumOf { record -> record.size } }
            val summary = summarizeStorageAnalysis(result)
            assertSame(result, summary.result)
            assertEquals(result.bytes, summary.totalBytes)
            assertEquals(expectedCategories, summary.categories)
            assertEquals(files.sortedByDescending { it.size }.take(10), summary.largest)
        }
    }

    @Test fun overflowMatchesExistingLongTotals() {
        val files = listOf(StorageAnalysis.Record(File("a.jpg"), Long.MAX_VALUE, 0),
            StorageAnalysis.Record(File("b.jpg"), 1, 0))
        val summary = summarizeStorageAnalysis(StorageAnalysis.Result(files, 1, 0, false))
        assertEquals(Long.MIN_VALUE, summary.totalBytes)
        assertEquals(listOf(FileKind.Image to Long.MIN_VALUE), summary.categories)
    }

    @Test fun cancellationIsPropagatedWhileSummarizing() {
        val result = StorageAnalysis.Result(List(20) { StorageAnalysis.Record(File("$it.jpg"), 1, 0) }, 1, 0, false)
        val cancelled = CancellationException("cancelled")
        var calls = 0
        try {
            summarizeStorageAnalysis(result) { if (++calls == 5) throw cancelled }
            fail("Cancellation was swallowed")
        } catch (actual: CancellationException) {
            assertSame(cancelled, actual)
            assertEquals(5, calls)
        }
    }
}
