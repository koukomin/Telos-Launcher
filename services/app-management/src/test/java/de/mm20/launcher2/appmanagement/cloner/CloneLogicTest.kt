package de.mm20.launcher2.appmanagement.cloner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloneLogicTest {

    @Test
    fun parseCloneUserIdsRequiresExactProfileName() {
        val output = """
            Users:
                UserInfo{0:Owner:13} running
                UserInfo{10:Work profile:1030} running
                UserInfo{11:LauncherClone:1010} running
                UserInfo{12:LauncherCloneEvil:1010} running
                UserInfo{13:My LauncherClone:1010} running
        """.trimIndent()
        assertEquals(listOf(11), CloneLogic.parseCloneUserIds(output))
    }

    @Test
    fun parseCloneUserIdsDedupesAndRejectsPrimaryUser() {
        val output = """
            UserInfo{0:LauncherClone:13} running
            UserInfo{999:LauncherClone:1010} running
            UserInfo{999:LauncherClone:1010} running
        """.trimIndent()
        assertEquals(listOf(999), CloneLogic.parseCloneUserIds(output))
    }

    @Test
    fun parseCreatedUserIdRejectsPrimaryAndGarbage() {
        assertEquals(11, CloneLogic.parseCreatedUserId("Success: created user id 11"))
        assertNull(CloneLogic.parseCreatedUserId("Success: created user id 0"))
        assertNull(CloneLogic.parseCreatedUserId("Error: could not create user"))
    }

    @Test
    fun packageNameValidationRejectsShellAndPathInjection() {
        assertTrue(CloneLogic.isValidPackageName("com.whatsapp"))
        assertFalse(CloneLogic.isValidPackageName("com.whatsapp; rm -rf /"))
        assertFalse(CloneLogic.isValidPackageName("../com.whatsapp"))
        assertFalse(CloneLogic.isValidPackageName("com..whatsapp"))
        assertFalse(CloneLogic.isValidPackageName("whatsapp"))
        assertFalse(CloneLogic.isValidPackageName(""))
    }

    @Test
    fun dedupeKeepsFirstEngineRowPerPackageAndUser() {
        val shizuku = CloneInstance("com.whatsapp", 11, "WhatsApp", "Shizuku Engine")
        val oemDuplicate = CloneInstance("com.whatsapp", 11, "WhatsApp", "OEM Dual App")
        val otherUser = CloneInstance("com.whatsapp", 999, "WhatsApp", "OEM Dual App")
        assertEquals(
            listOf(shizuku, otherUser),
            CloneLogic.dedupe(listOf(shizuku, oemDuplicate, otherUser)),
        )
    }
}
