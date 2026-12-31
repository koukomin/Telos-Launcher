package de.mm20.launcher2.ui.files

import de.mm20.launcher2.helper.StorageAnalysis

internal data class StorageAnalysisSummary(
    val result: StorageAnalysis.Result,
    val totalBytes: Long,
    val categories: List<Pair<FileKind, Long>>,
    val largest: List<StorageAnalysis.Record>,
)

/** Compute once per scan on a worker thread; ties retain the scan order. */
internal fun summarizeStorageAnalysis(
    result: StorageAnalysis.Result,
    checkpoint: () -> Unit = {},
): StorageAnalysisSummary {
    val byKind = linkedMapOf<FileKind, Long>()
    var total = 0L
    for (record in result.files) {
        checkpoint()
        val kind = FileKind.of(record.file.name, false)
        byKind[kind] = (byKind[kind] ?: 0L) + record.size
        total += record.size
    }
    val categories = byKind.entries.sortedByDescending { it.value }.map { it.key to it.value }
    val largest = result.files.sortedWith { left, right ->
        checkpoint()
        right.size.compareTo(left.size)
    }.take(10)
    return StorageAnalysisSummary(result, total, categories, largest)
}
