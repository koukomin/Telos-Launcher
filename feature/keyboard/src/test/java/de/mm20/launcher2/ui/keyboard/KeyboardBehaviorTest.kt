package de.mm20.launcher2.ui.keyboard

import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KeyboardBehaviorTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun alternateLettersUseTheActiveLocaleAndShiftState() {
        val greek = Locale.forLanguageTag("el")
        val turkish = Locale.forLanguageTag("tr")
        assertEquals("ά", keyboardLetterCase("ά", false, greek))
        assertEquals("Ά", keyboardLetterCase("ά", true, greek))
        assertEquals("İ", keyboardLetterCase("i", true, turkish))
    }

    @Test
    fun shortenedRowsAreInsetSymmetricallyWithoutOverindenting() {
        assertEquals(0f, KeyboardChrome.rowInset(10, 11), 0f)
        assertEquals(0f, KeyboardChrome.rowInset(10, 10), 0f)
        assertEquals(0.5f, KeyboardChrome.rowInset(10, 9), 0f)
        assertEquals(1f, KeyboardChrome.rowInset(10, 8), 0f)
        assertEquals(1f, KeyboardChrome.rowInset(10, 5), 0f)
    }

    @Test
    fun successfulAtomicWritePublishesAllBytes() {
        val target = folder.newFile("el.txt").apply { writeText("παλιό\n") }
        publishKeyboardDictionary(target, "καινούριο\n")
        assertEquals("καινούριο\n", target.readText())
        assertEquals(listOf("el.txt"), folder.root.list()?.toList())
    }

    @Test
    fun unsupportedAtomicMoveFallsBackToSameDirectoryRename() {
        val target = folder.newFile("en.txt").apply { writeText("old\n") }
        publishKeyboardDictionary(
            target, "new\n", atomicMove = { from, to ->
                throw AtomicMoveNotSupportedException(from.path, to.path, "simulated")
            },
        )
        assertEquals("new\n", target.readText())
        assertEquals(listOf("en.txt"), folder.root.list()?.toList())
    }

    @Test
    fun failedRenamePreservesPreviousDictionaryAndRemovesTemporaryFile() {
        val target = folder.newFile("en.txt").apply { writeText("old\n") }
        assertThrows(IOException::class.java) {
            publishKeyboardDictionary(
                target, "new\n", atomicMove = { from, to ->
                    throw AtomicMoveNotSupportedException(from.path, to.path, "simulated")
                },
                rename = { _, _ -> false },
            )
        }
        assertEquals("old\n", target.readText())
        assertEquals(listOf("en.txt"), folder.root.list()?.toList())
    }
}
