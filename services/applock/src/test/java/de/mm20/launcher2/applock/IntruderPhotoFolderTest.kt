package de.mm20.launcher2.applock

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntruderPhotoFolderTest {
    @Test
    fun `new selection is saved before previous permission is released`() = runBlocking {
        val events = mutableListOf<String>()
        commitIntruderPhotoFolder("old", "new", { events.add("save:$it") }, { events.add("release:$it") })
        assertEquals(listOf("save:new", "release:old"), events)
    }

    @Test
    fun `failed save keeps previous permission`() = runBlocking {
        var released = false
        var failed = false
        try {
            commitIntruderPhotoFolder("old", "new", { throw IOException("save failed") }, { released = true })
        } catch (_: IOException) {
            failed = true
        }
        assertTrue(failed)
        assertTrue(!released)
    }

    @Test
    fun `reselecting same folder does not release its grant`() = runBlocking {
        val events = mutableListOf<String>()
        commitIntruderPhotoFolder("same", "same", { events.add("save:$it") }, { events.add("release:$it") })
        assertEquals(listOf("save:same"), events)
    }
}
