package de.mm20.launcher2.comms.scrobble

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ScrobbleQueueStorageTest {
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("synthetic-queue", Context.MODE_PRIVATE)
    private var unlocked = false
    private var encryptionAvailable = true

    private fun storage() = ScrobbleQueueStorage(
        prefs,
        encrypt = { if (encryptionAvailable) "ENC:$it" else error("keystore unavailable") },
        decrypt = { raw -> when {
            raw.startsWith("ENC:") -> raw.removePrefix("ENC:")
            raw.startsWith("LOCKED:") && unlocked -> raw.removePrefix("LOCKED:")
            else -> ""
        } },
    )

    private fun entry(title: String) = JSONObject().put("s", "fake").put("t", title)

    @Before fun clear() { prefs.edit().clear().commit() }

    @Test fun unreadableQueueIsPreservedWhileNewEntriesAreStored() {
        val raw = "LOCKED:[{\"s\":\"fake\",\"t\":\"old\"}]"
        prefs.edit().putString("queue", raw).commit()
        val storage = storage()
        assertTrue(storage.hasUnavailableEntries())
        assertEquals(0, storage.read().length())
        storage.write(JSONArray().put(entry("new")))
        val preserved = prefs.all.filterKeys { it.startsWith("queue_unreadable_") }.values.single()
        assertEquals(raw, preserved)
        assertEquals("new", storage.read().getJSONObject(0).getString("t"))
        assertTrue(storage.hasUnavailableEntries())
    }

    @Test fun recoveredEntriesAreMergedBeforeNewOnes() {
        prefs.edit().putString("queue", "LOCKED:[{\"s\":\"fake\",\"t\":\"old\"}]").commit()
        val storage = storage()
        storage.write(JSONArray().put(entry("new")))
        unlocked = true
        val merged = storage.read()
        assertEquals(2, merged.length())
        assertEquals("old", merged.getJSONObject(0).getString("t"))
        assertEquals("new", merged.getJSONObject(1).getString("t"))
        assertFalse(storage.hasUnavailableEntries())
        assertEquals("old", storage.read().getJSONObject(0).getString("t"))
    }

    @Test fun failedRecoveryEncryptionKeepsTheOriginalBytes() {
        val raw = "LOCKED:[{\"s\":\"fake\",\"t\":\"old\"}]"
        prefs.edit().putString("queue", raw).commit()
        val storage = storage()
        storage.write(JSONArray().put(entry("new")))
        unlocked = true
        encryptionAvailable = false
        assertEquals("new", storage.read().getJSONObject(0).getString("t"))
        assertEquals(raw, prefs.all.filterKeys { it.startsWith("queue_unreadable_") }.values.single())
        assertTrue(storage.hasUnavailableEntries())
    }

    @Test fun clearDeletesPreservedBytesAndAdvancesTheGeneration() {
        prefs.edit().putString("queue", "unreadable").commit()
        val storage = storage()
        storage.write(JSONArray().put(entry("new")))
        val before = prefs.getLong("queue_generation", 0L)
        storage.clear()
        assertEquals(before + 1L, prefs.getLong("queue_generation", 0L))
        assertFalse(storage.hasUnavailableEntries())
        assertEquals(0, storage.read().length())
    }

    @Test fun laterRecoveryWaitsForTheOldestUnreadableQueue() {
        prefs.edit()
            .putString("queue_unreadable_0001", "LOCKED:[{\"s\":\"fake\",\"t\":\"oldest\"}]")
            .putString("queue_unreadable_0002", "ENC:[{\"s\":\"fake\",\"t\":\"later\"}]")
            .putString("queue", "ENC:[{\"s\":\"fake\",\"t\":\"new\"}]")
            .commit()
        val storage = storage()
        assertEquals("new", storage.read().getJSONObject(0).getString("t"))
        assertTrue(storage.hasUnavailableEntries())
        unlocked = true
        val merged = storage.read()
        assertEquals(listOf("oldest", "later", "new"), (0 until merged.length()).map { merged.getJSONObject(it).getString("t") })
        assertFalse(storage.hasUnavailableEntries())
    }

    @Test fun recoveredQueuesRespectTheExistingFiveHundredEntryLimit() {
        val old = JSONArray()
        repeat(499) { old.put(entry("old-$it")) }
        prefs.edit().putString("queue", "LOCKED:$old").commit()
        val storage = storage()
        storage.write(JSONArray().put(entry("new-1")).put(entry("new-2")).put(entry("new-3")))
        unlocked = true
        val merged = storage.read()
        assertEquals(500, merged.length())
        assertEquals("old-2", merged.getJSONObject(0).getString("t"))
        assertEquals("new-3", merged.getJSONObject(499).getString("t"))
    }
}
