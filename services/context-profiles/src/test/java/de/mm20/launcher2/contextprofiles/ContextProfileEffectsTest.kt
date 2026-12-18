package de.mm20.launcher2.contextprofiles

import de.mm20.launcher2.preferences.ContextPrivateDnsMode
import de.mm20.launcher2.preferences.ContextProfile
import de.mm20.launcher2.preferences.ContextProfileTrigger
import de.mm20.launcher2.preferences.FreezeProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextProfileEffectsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `context profile backward compatibility with default network and freeze effects`() {
        val legacyJson = """
            {
                "id": "work_1",
                "name": "Work",
                "trigger": {"type": "manual"}
            }
        """.trimIndent()

        val decoded = json.decodeFromString<ContextProfile>(legacyJson)
        assertEquals("work_1", decoded.id)
        assertEquals("Work", decoded.name)
        assertFalse(decoded.autoFreezeSweep)
        assertNull(decoded.torOverride)
        assertNull(decoded.vpnOverride)
        assertNull(decoded.privateDnsOverride)
        assertNull(decoded.freezeProfileOverride)
    }

    @Test
    fun `context profile round trips freeze and network effects`() {
        val profile = ContextProfile(
            id = "gaming_1",
            name = "Gaming",
            trigger = ContextProfileTrigger.Manual,
            freezeProfileOverride = FreezeProfile.Aggressive,
            autoFreezeSweep = true,
            torOverride = true,
            vpnOverride = false,
            privateDnsOverride = ContextPrivateDnsMode.Automatic,
        )

        val encoded = json.encodeToString(ContextProfile.serializer(), profile)
        val fields = json.parseToJsonElement(encoded).jsonObject
        assertEquals(JsonPrimitive(false), fields["vpnOverride"])
        assertEquals(JsonPrimitive("automatic"), fields["privateDnsOverride"])
        val decoded = json.decodeFromString<ContextProfile>(encoded)

        assertEquals(FreezeProfile.Aggressive, decoded.freezeProfileOverride)
        assertTrue(decoded.autoFreezeSweep)
        assertEquals(true, decoded.torOverride)
        assertEquals(false, decoded.vpnOverride)
        assertEquals(ContextPrivateDnsMode.Automatic, decoded.privateDnsOverride)
    }
}
