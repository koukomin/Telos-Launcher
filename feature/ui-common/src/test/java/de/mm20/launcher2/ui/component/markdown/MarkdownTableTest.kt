package de.mm20.launcher2.ui.component.markdown

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownTableTest {
    @Test
    fun releaseNoteTableKeepsRowsAndCells() {
        val rows = parseMarkdownTableRows(
            """
            | File | For |
            | --- | --- |
            | `telos-arm64-v8a.apk` | All modern phones |
            | **telos-armeabi-v7a.apk** | Old 32-bit ARM phones |
            """.trimIndent()
        )
        assertEquals(
            listOf(
                listOf("File", "For"),
                listOf("telos-arm64-v8a.apk", "All modern phones"),
                listOf("telos-armeabi-v7a.apk", "Old 32-bit ARM phones"),
            ),
            rows,
        )
    }
}
