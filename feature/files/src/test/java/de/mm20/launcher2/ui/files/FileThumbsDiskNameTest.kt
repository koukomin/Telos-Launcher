package de.mm20.launcher2.ui.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileThumbsDiskNameTest {

    @Test
    fun diskNameIsStableSha256Prefix() {
        val name = FileThumbs.diskName("/storage/emulated/0/Pictures/a.jpg|1|2|256")
        assertEquals(name, FileThumbs.diskName("/storage/emulated/0/Pictures/a.jpg|1|2|256"))
        assertTrue(name.matches(Regex("[a-f0-9]{32}\\.jpg")))
    }

    @Test
    fun hashCodeCollidingKeysGetDifferentNames() {
        // "Aa" and "BB" share a Java/Kotlin String hashCode (2112).
        assertEquals("Aa".hashCode(), "BB".hashCode())
        assertNotEquals(FileThumbs.diskName("Aa"), FileThumbs.diskName("BB"))
    }
}
