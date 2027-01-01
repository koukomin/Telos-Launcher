package de.mm20.launcher2.ui.component.markdown

import org.junit.Assert.assertEquals
import org.junit.Test
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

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

    @Test
    fun escapedPipesAndEmptyColumnsDoNotShiftCells() {
        val raw = """
            | Header | Value | Empty |
            | --- | --- | --- |
            | A \| B | `x\|y` | |
            ||2||
            | short | row |
            | a | b | c | ignored |
            | --- | --- | --- |
        """.trimIndent()
        assertEquals(
            listOf(
                listOf("Header", "Value", "Empty"),
                listOf("A | B", "x|y", ""),
                listOf("", "2", ""),
                listOf("short", "row", ""),
                listOf("a", "b", "c"),
                listOf("---", "---", "---"),
            ),
            parseMarkdownTableRows(raw),
        )
    }

    @Test
    fun existingAstUsesOriginalTextOffsetsAndTreatsHtmlAsPlainText() {
        val raw = """
            Release notes

            | File | For |
            | --- | --- |
            | [Link](https://example.com) | <script>example()</script> |
        """.trimIndent()
        val root = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(raw)
        val table = root.children.single { it.type == GFMElementTypes.TABLE }
        assertEquals(
            listOf(listOf("File", "For"), listOf("Link", "<script>example()</script>")),
            parseMarkdownTableRows(table, raw),
        )
    }
}
