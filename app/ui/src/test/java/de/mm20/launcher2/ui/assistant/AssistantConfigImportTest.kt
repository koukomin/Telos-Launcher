package de.mm20.launcher2.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantConfigImportTest {
    private val valid = """{"order":["com.example.one"],"pinned":["com.example.one"],"hidden":[],"custom":[],"modes":{"com.example.one":"voice"},"directLaunchLast":true}"""
    private fun read(text: String) = AssistantConfigImport.read(text.byteInputStream(), "com.example.telos")

    @Test fun validConfigKeepsExplicitSelectionsOnly() {
        val config = read(valid)
        assertEquals(listOf("com.example.one"), config.order)
        assertEquals(setOf("com.example.one"), config.pinned)
        assertEquals(mapOf("com.example.one" to "voice"), config.modes)
        assertTrue(config.hidden.isEmpty())
        assertTrue(config.custom.isEmpty())
    }

    @Test fun missingFieldsCannotClearConfig() {
        assertTrue(runCatching { read("{}") }.isFailure)
        assertTrue(runCatching { read(valid + "{}") }.isFailure)
    }

    @Test fun invalidPackageAndTypesFailEntireConfig() {
        for (bad in listOf(
            valid.replace("com.example.one", "com.example.telos"),
            valid.replace("com.example.one", "../other"),
            valid.replace("\"voice\"", "\"invalid\""),
            valid.replace("true", "\"true\""),
            valid.replace("\"com.example.one\"", "123"),
        )) {
            assertTrue(runCatching { read(bad) }.isFailure)
        }
    }

    @Test fun oversizeAndDeeplyNestedInputsAreRejected() {
        assertTrue(runCatching { read(" ".repeat(AssistantConfigImport.MAX_BYTES + 1)) }.isFailure)
        assertTrue(runCatching { read("[".repeat(10_000) + "]".repeat(10_000)) }.isFailure)
        assertTrue(runCatching { read(valid.replace("[]", "[[[]]]")) }.isFailure)
    }
}
