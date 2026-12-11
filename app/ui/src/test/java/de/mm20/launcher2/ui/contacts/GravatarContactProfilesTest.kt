package de.mm20.launcher2.ui.contacts

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class GravatarContactProfilesTest {
    private val hash = requireNotNull(GravatarContactProfiles.emailHash("person@example.invalid"))

    @Test fun addressNormalizationDoesNotRemoveProviderSpecificTags() {
        assertEquals(hash, GravatarContactProfiles.emailHash(" Person@Example.Invalid "))
        assertNotEquals(hash, GravatarContactProfiles.emailHash("person+work@example.invalid"))
        assertNull(GravatarContactProfiles.emailHash("Person Example"))
        assertNull(GravatarContactProfiles.emailHash("a@b@c"))
    }

    @Test fun rejectsMissingOrMismatchedPrimaryEmailHash() {
        assertNull(GravatarContactProfiles.parse(hash, "{}"))
        assertNull(GravatarContactProfiles.parse(hash, """{"hash":"${"0".repeat(64)}","display_name":"Same name"}"""))
        assertNull(GravatarContactProfiles.parse(hash, "{"))
    }

    @Test fun usesOnlyPublicFieldsAndApprovedProviderUrls() {
        val json = JSONObject(mapOf(
            "hash" to hash,
            "display_name" to "Example Person",
            "company" to "Example Co",
            "job_title" to "Designer",
            "profile_url" to "https://gravatar.com/example",
            "avatar_url" to "https://0.gravatar.com/avatar/$hash",
            "contact_info" to mapOf("email" to "ignored@example.invalid"),
        ))
        val match = requireNotNull(GravatarContactProfiles.parse(hash, json.toString()))
        assertEquals("Example Co", match.company)
        assertEquals("https://gravatar.com/example", match.profileUrl)
        assertTrue(match.hasAvatar)
        json.put("profile_url", "https://gravatar.com@other.example/profile")
        json.put("avatar_url", "https://other.example/avatar")
        val untrusted = requireNotNull(GravatarContactProfiles.parse(hash, json.toString()))
        assertNull(untrusted.profileUrl)
        assertFalse(untrusted.hasAvatar)
    }
}
